package io.github.witch.litelib.command;

import dev.jorel.commandapi.CommandAPI;
import io.github.witch.litelib.autoreg.AutoRegistrar;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * An annotated root that discovers and registers its own command subtree. Construct
 * it normally, then call register during the owning plugin's onEnable. Constructors
 * never scan or call subclass hooks. The registry handles cleanup on plugin disable.
 *
 * @param <P> the owning plugin type, available to subclass factories through plugin()
 */
public abstract class AbstractMainCommand<P extends JavaPlugin> extends BaseCommand implements AutoCloseable {
    private final P plugin;
    private final List<String> packages;
    private CommandRegistry registry;
    private State state = State.NEW;

    /** Scans this concrete class's package recursively when no packages are supplied. */
    protected AbstractMainCommand(P plugin, String... packages) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        Objects.requireNonNull(packages, "packages");
        this.packages = packages.length == 0 ? List.of(getClass().getPackageName()) : List.of(packages);
    }

    protected final P plugin() {
        return plugin;
    }

    /** Optional AutoReg filters or scanner configuration. Root ownership is enforced afterwards. */
    protected void configureDiscovery(AutoRegistrar registrar) {
    }

    /** Returns the requested concrete type; override selected cases for constructor injection. */
    protected BaseCommand createCommand(Class<? extends BaseCommand> type) {
        return AutoRegistrar.tryNoArgConstruct(type);
    }

    /** Includes this root once and discovers only nodes whose annotation ancestry reaches it. */
    public final void register() {
        requireServerThread();
        if (state != State.NEW) {
            throw new IllegalStateException("Main command is already " + state.name().toLowerCase(Locale.ROOT));
        }
        if (!plugin.isEnabled() || !CommandAPI.isLoaded()) {
            throw new IllegalStateException("Register main commands during onEnable, with the CommandAPI plugin loaded");
        }
        var candidate = new CommandRegistry(plugin);
        state = State.REGISTERING;
        try {
            var scope = MainCommandScope.descendantsOf(getClass());
            var registrar = AutoRegistrar.create(getClass()).addPackages(packages.toArray(String[]::new));
            configureDiscovery(registrar);
            var children = registrar.filter(scope).<BaseCommand>discover(BaseCommand.class, this::constructCommand);
            candidate.add(this).add(children.toArray(BaseCommand[]::new)).register();
            registry = candidate;
            state = State.REGISTERED;
        } catch (RuntimeException | Error failure) {
            try {
                candidate.close();
            } catch (RuntimeException | Error cleanup) {
                failure.addSuppressed(cleanup);
            } finally {
                state = State.NEW;
            }
            throw failure;
        }
    }

    private BaseCommand constructCommand(Class<? extends BaseCommand> type) {
        BaseCommand command = createCommand(type);
        if (command != null && command.getClass() != type) {
            throw new IllegalArgumentException("Main command factory must return the requested concrete type: " + type.getName());
        }
        return command;
    }

    /** Idempotent. Closed roots cannot be registered again; failed registrations can be retried. */
    @Override
    public final void close() {
        requireServerThread();
        if (state == State.CLOSED) return;
        if (state == State.REGISTERING) {
            throw new IllegalStateException("Cannot close a main command from its registration callbacks");
        }
        state = State.CLOSED;
        try {
            if (registry != null) registry.close();
        } finally {
            registry = null;
        }
    }

    private static void requireServerThread() {
        if (!Bukkit.isPrimaryThread()) {
            throw new IllegalStateException("Main command registration and cleanup must run on the server thread");
        }
    }

    private enum State { NEW, REGISTERING, REGISTERED, CLOSED }
}
