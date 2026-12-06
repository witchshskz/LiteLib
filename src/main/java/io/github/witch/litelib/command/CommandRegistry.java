package io.github.witch.litelib.command;

import dev.jorel.commandapi.CommandAPI;
import dev.jorel.commandapi.CommandAPICommand;
import dev.jorel.commandapi.CommandPermission;
import dev.jorel.commandapi.RegisteredCommand;
import dev.jorel.commandapi.arguments.IntegerArgument;
import io.github.witch.litelib.autoreg.AutoRegistrar;
import org.bukkit.command.Command;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * Builds and publishes a plugin-owned command forest. Add or scan nodes, then call
 * register during the owner's onEnable on the server thread. A registry is single-use;
 * close removes its roots and aliases and is also called when its owner is disabled.
 */
public final class CommandRegistry implements AutoCloseable {
    private final JavaPlugin owner;
    private final List<BaseCommand> commands = new ArrayList<>();
    private final List<CommandAPICommand> nativeRoots = new ArrayList<>();
    private final Set<String> publishedLabels = new LinkedHashSet<>();
    private final Set<RegisteredCommand> requests = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Listener disableListener = new Listener() {
        @EventHandler
        public void onDisable(PluginDisableEvent event) {
            if (event.getPlugin() == owner) {
                close();
            }
        }
    };
    private State state = State.BUILDING;

    public CommandRegistry(JavaPlugin owner) {
        this.owner = Objects.requireNonNull(owner, "owner");
    }

    public CommandRegistry add(BaseCommand... nodes) {
        requireBuilding();
        Arrays.stream(nodes).map(node -> Objects.requireNonNull(node, "node")).forEach(commands::add);
        return this;
    }

    /**
     * Adds a programmatically named root, for example a configured slot shortcut.
     * It shares collision checks, rollback, namespace and disable cleanup with annotated nodes.
     * Finish configuring the builder before calling register; the registry registers a copy.
     */
    public CommandRegistry addRoot(CommandAPICommand command) {
        requireBuilding();
        nativeRoots.add(Objects.requireNonNull(command, "command"));
        return this;
    }

    public CommandRegistry scan(Class<?> anchor, String... packages) {
        requireBuilding();
        commands.addAll(AutoRegistrar.create(anchor).addPackages(packages)
                .filter(type -> type.isAnnotationPresent(CommandInfo.class)).discover(BaseCommand.class));
        return this;
    }

    public CommandRegistry scan(Class<?> anchor, Function<Class<? extends BaseCommand>, ? extends BaseCommand> factory,
                                String... packages) {
        requireBuilding();
        commands.addAll(AutoRegistrar.create(anchor).addPackages(packages)
                .filter(type -> type.isAnnotationPresent(CommandInfo.class)).discover(BaseCommand.class, factory));
        return this;
    }

    /** Validates and configures every node before registering the first root. */
    public CommandRegistry register() {
        requireBuilding();
        requireServerThread();
        if (!owner.isEnabled() || !CommandAPI.isLoaded()) {
            throw new IllegalStateException("Register commands during onEnable, with the CommandAPI plugin loaded");
        }
        var roots = new ArrayList<CommandAPICommand>();
        if (!commands.isEmpty()) {
            new CommandTree(commands).roots.stream().map(this::compile).forEach(roots::add);
        }
        for (var prototype : nativeRoots) {
            var root = prototype.copy();
            // CommandAPI 11 copies metadata and arguments but leaves the executor empty.
            root.getExecutor().getNormalExecutors().addAll(prototype.getExecutor().getNormalExecutors());
            root.getExecutor().getResultingExecutors().addAll(prototype.getExecutor().getResultingExecutors());
            root.withRequirement(sender -> state != State.CLOSED);
            roots.add(root);
        }
        if (roots.isEmpty()) throw new IllegalArgumentException("A command registry must contain at least one root");
        String namespace = owner.getName().toLowerCase(Locale.ROOT);
        var rootLabels = new HashSet<String>();
        for (var root : roots) {
            for (String label : labels(root)) {
                if (!label.matches("[a-z0-9][a-z0-9_-]*") || !rootLabels.add(label)) {
                    throw new IllegalArgumentException("Invalid or duplicate command label: " + label);
                }
                for (String key : List.of(label, namespace + ':' + label)) {
                    if (Bukkit.getCommandMap().getCommand(key) != null) {
                        throw new IllegalArgumentException("Command label is already registered: " + key);
                    }
                }
            }
        }
        try {
            for (int i = 0; i < roots.size(); i++) {
                var labels = new ArrayList<String>();
                for (String label : labels(roots.get(i))) {
                    labels.add(label);
                    labels.add(namespace + ':' + label);
                }
                int previousRequests = CommandAPI.getRegisteredCommands().size();
                try {
                    roots.get(i).register(namespace);
                } finally {
                    requests.addAll(CommandAPI.getRegisteredCommands().subList(previousRequests,
                            CommandAPI.getRegisteredCommands().size()));
                    publishedLabels.addAll(labels);
                }
            }
            Bukkit.getPluginManager().registerEvents(disableListener, owner);
            state = State.REGISTERED;
            return this;
        } catch (RuntimeException e) {
            try {
                close();
            } catch (RuntimeException cleanup) {
                e.addSuppressed(cleanup);
            }
            throw new IllegalStateException("Could not register command tree for " + owner.getName(), e);
        }
    }

    private static List<String> labels(CommandAPICommand command) {
        var labels = new ArrayList<>(List.of(command.getAliases()));
        labels.addFirst(command.getName());
        return labels;
    }

    private CommandAPICommand compile(CommandTree.Node node) {
        var command = new CommandAPICommand(node.name);
        node.command.configure(command);
        if (!command.getSubcommands().isEmpty()) {
            throw new IllegalArgumentException("Declare children with @CommandInfo(parent=...): /" + node.path());
        }
        if (!node.children.isEmpty() && !command.getArguments().isEmpty()) {
            throw new IllegalArgumentException("Literal groups cannot declare arguments; put arguments on a leaf: /" + node.path());
        }
        node.requirement = command.getRequirements();
        command.withAliases(node.aliases.toArray(String[]::new))
                .withShortDescription(node.info.description())
                .withRequirement(sender -> state != State.CLOSED && node.canUse(sender));
        if (!node.info.permission().isEmpty()) {
            command.withPermission(node.info.permission());
        } else {
            command.withPermission(CommandPermission.NONE);
        }
        if (node.info.usage().length > 0) {
            command.withUsage(Arrays.stream(node.info.usage()).map(usage -> '/' + node.path() + ' ' + usage).toArray(String[]::new));
        }
        for (var child : node.children) {
            command.withSubcommand(compile(child));
        }
        if (!node.children.isEmpty()) {
            command.withSubcommand(new CommandAPICommand("help")
                    .withOptionalArguments(new IntegerArgument("page", 1))
                    .executes((sender, args) -> { CommandHelp.send(node, sender, (Integer) args.getOrDefault("page", 1)); }));
            if (!command.getExecutor().hasAnyExecutors()) {
                command.executes((sender, args) -> { CommandHelp.send(node, sender, 1); });
            }
        } else if (!command.getExecutor().hasAnyExecutors()) {
            throw new IllegalArgumentException("Leaf has no executor: /" + node.path());
        }
        return command;
    }

    @Override
    public void close() {
        requireServerThread();
        if (state == State.CLOSED) {
            return;
        }
        state = State.CLOSED;
        HandlerList.unregisterAll(disableListener);
        RuntimeException failure = null;
        var commandApiPlugin = Bukkit.getPluginManager().getPlugin("CommandAPI");
        for (String label : publishedLabels) {
            try {
                Command current = Bukkit.getCommandMap().getCommand(label);
                if (ownsLatestRequest(label) && (current == null
                        || current instanceof PluginIdentifiableCommand identifiable
                        && identifiable.getPlugin() == commandApiPlugin)) {
                    CommandAPI.unregister(label, false);
                }
            } catch (RuntimeException e) {
                if (failure == null) {
                    failure = new IllegalStateException("Could not remove every command owned by " + owner.getName());
                }
                failure.addSuppressed(e);
            }
        }
        publishedLabels.clear();
        requests.clear();
        commands.clear();
        nativeRoots.clear();
        if (failure != null) {
            throw failure;
        }
    }

    private boolean ownsLatestRequest(String label) {
        var registered = CommandAPI.getRegisteredCommands();
        int separator = label.indexOf(':');
        String namespace = separator >= 0 ? label.substring(0, separator) : null;
        String name = separator >= 0 ? label.substring(separator + 1) : label;
        for (int i = registered.size() - 1; i >= 0; i--) {
            var request = registered.get(i);
            if ((namespace == null || namespace.equals(request.namespace()))
                    && (name.equals(request.commandName()) || Arrays.asList(request.aliases()).contains(name))) {
                return requests.contains(request);
            }
        }
        return false;
    }

    private void requireBuilding() {
        if (state != State.BUILDING) {
            throw new IllegalStateException("Command registry is already " + state.name().toLowerCase(Locale.ROOT));
        }
    }

    private static void requireServerThread() {
        if (!Bukkit.isPrimaryThread()) {
            throw new IllegalStateException("Command registration and cleanup must run on the server thread");
        }
    }

    private enum State { BUILDING, REGISTERED, CLOSED }
}
