package io.github.witch.litelib.smoke;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import dev.jorel.commandapi.CommandAPI;
import dev.jorel.commandapi.CommandAPICommand;
import dev.jorel.commandapi.arguments.GreedyStringArgument;
import dev.jorel.commandapi.arguments.StringArgument;
import io.github.witch.litelib.autoreg.AutoRegistrar;
import io.github.witch.litelib.autoreg.AbstractRegisterHandler;
import io.github.witch.litelib.command.BaseCommand;
import io.github.witch.litelib.command.AbstractMainCommand;
import io.github.witch.litelib.command.CommandInfo;
import io.github.witch.litelib.command.CommandRegistry;
import io.github.witch.litelib.config.ConfigException;
import io.github.witch.litelib.config.ConfigManager;
import io.github.witch.litelib.smoke.autoreg.Tasks;
import io.github.witch.litelib.smoke.commands.Root;
import net.kyori.adventure.text.Component;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;

/** Real-server checks; this plugin shuts down its isolated server when finished. */
public final class SmokePlugin extends JavaPlugin {
    private final AtomicInteger count = new AtomicInteger();
    private Root commands;
    private Automatic automatic;

    @Override
    public void onEnable() {
        try {
            initializeCommands();
            automatic = new Automatic(this);
            automatic.register();
            getServer().getScheduler().runTaskLater(this, this::verify, 10L);
        } catch (Throwable failure) {
            fail(failure);
        }
    }

    private void verify() {
        try {
            verifySharedLibraries();
            verifyAutoReg();
            verifyConfigurations();
            verifyCommands();
        } catch (Throwable failure) {
            fail(failure);
        }
    }

    private void verifySharedLibraries() throws Exception {
        var liteLib = getServer().getPluginManager().getPlugin("LiteLib");
        check(liteLib != null && liteLib.isEnabled(), "LiteLib is not enabled");
        for (String name : List.of("com.zaxxer.hikari.HikariDataSource", "redis.clients.jedis.JedisPool",
                "org.postgresql.Driver", "org.apache.commons.math3.util.FastMath",
                "org.apache.commons.collections4.Bag")) {
            var consumerType = Class.forName(name, false, getClassLoader());
            check(consumerType == Class.forName(name, false, liteLib.getClass().getClassLoader()), "Unshared type: " + name);
            var witchKit = getServer().getPluginManager().getPlugin("WitchKit");
            if (witchKit != null) {
                check(witchKit.isEnabled(), "WitchKit is not enabled");
                check(consumerType == Class.forName(name, false, witchKit.getClass().getClassLoader()), "WitchKit did not join LiteLib: " + name);
            }
        }
        check(Component.class == Class.forName(Component.class.getName(), false, getClassLoader()), "Adventure identity differs");
        var config = new HikariConfig();
        config.setJdbcUrl("jdbc:sqlite::memory:");
        config.setMaximumPoolSize(1);
        try (var pool = new HikariDataSource(config); var connection = pool.getConnection();
             var query = connection.createStatement(); var result = query.executeQuery("SELECT 1")) {
            check(result.next() && result.getInt(1) == 1, "Hikari cannot use Paper's SQLite driver");
        }
    }

    private void verifyAutoReg() {
        var events = new ArrayList<String>();
        var handler = new AbstractRegisterHandler<Tasks.Task>(Tasks.Task.class) {
            public void register(Tasks.Task target) { events.add("+" + target.getClass().getSimpleName()); }
            public void unregister(Tasks.Task target) { events.add("-" + target.getClass().getSimpleName()); }
        };
        var registration = AutoRegistrar.create(getClass()).addPackages("io.github.witch.litelib.smoke.autoreg")
                .filter(type -> type.isAnnotationPresent(Tasks.Mark.class)).registerToHandler(handler);
        check(registration.instances().size() == 2, "AutoReg did not discover this plugin's own JAR");
        registration.close();
        registration.close();
        check(events.equals(List.of("+First", "+Second", "-Second", "-First")), "AutoReg lifecycle differs: " + events);
    }

    private void verifyConfigurations() throws Exception {
        var configs = new ConfigManager(this);
        var main = configs.load("config-fixture.yml", yaml -> {
            if (!yaml.isInt("limits.kits") || yaml.getInt("limits.kits") < 1) {
                throw new IllegalArgumentException("limits.kits must be a positive integer");
            }
        });
        var messages = configs.load("lang/config-messages.yml");
        check("你好，配置模块".equals(messages.snapshot().getString("welcome")), "Bundled UTF-8 configuration was not loaded");
        main.save(yaml -> yaml.set("limits.kits", 7));
        check(main.snapshot().getInt("limits.kits") == 7, "Configuration save was not published");
        String mainText = Files.readString(main.path());
        String messagesText = Files.readString(messages.path());
        check(mainText.contains("# ConfigManager smoke fixture") && mainText.contains("# configured limit"),
                "Configuration comments were lost during save");
        var snapshot = main.snapshot();
        snapshot.set("limits.kits", 99);
        check(main.snapshot().getInt("limits.kits") == 7, "Mutable configuration snapshot escaped into managed state");
        try {
            Files.writeString(main.path(), "limits:\n  kits: 9\n");
            Files.writeString(messages.path(), "welcome: [");
            boolean failed = false;
            try {
                configs.reloadAll();
            } catch (ConfigException expected) {
                failed = true;
                check(expected.path().equals(messages.path()), "Reload error did not identify its file");
            }
            check(failed && main.snapshot().getInt("limits.kits") == 7, "Failed reload partially replaced configuration state");
        } finally {
            Files.writeString(main.path(), mainText);
            Files.writeString(messages.path(), messagesText);
        }
        configs.reloadAll();
        check(configs.get("config-fixture.yml") == main, "Reload replaced a stable file handle");
        getLogger().info("Verified plugin-scoped YAML resources, comments, explicit saves and transactional reloads");
    }

    private void initializeCommands() {
        commands = new Root(this);
        commands.register();
        expectIllegalState(commands::register, "A main command registered twice");
        var closed = new Root(this);
        closed.close();
        closed.close();
        expectIllegalState(closed::register, "A closed main command registered again");
        var retry = new RetryMain(this);
        expectIllegalState(retry::register, "Recursive registration was accepted");
        expectIllegalState(retry::register, "Closing during registration was accepted");
        retry.register();
        retry.close();
        var nativeFailure = new BadMain(this);
        expectIllegalState(nativeFailure::register, "Invalid native arguments were registered");
        expectIllegalState(nativeFailure::register, "Retrying a failed native registration did not fail cleanly");
        nativeFailure.close();
        var wrongFactory = new WrongFactoryMain(this);
        expectIllegalState(wrongFactory::register, "A factory changed the annotation tree through a different runtime type");
        wrongFactory.close();
        boolean rolledBack = false;
        try {
            new CommandRegistry(this).add(new RollbackGood(), new RollbackBad()).register();
        } catch (IllegalStateException expected) {
            rolledBack = true;
        }
        check(rolledBack, "Native registration failure did not roll back");
    }

    private void verifyCommands() {
        check(getServer().getCommandMap().getCommand("llretry") == null, "A closed retry command was published");
        check(getServer().getCommandMap().getCommand("llbad") == null, "A failed main command was published");
        check(getServer().getCommandMap().getCommand("ll-other-root") == null, "Another root was registered by discovery");
        check(getServer().getCommandMap().getCommand("ll-substitute") == null, "A factory published an unrelated root");
        dispatch("llprobe admin echo 3");
        dispatch("llp a say 4");
        dispatch("litelibsmoke:llp admin echo 2");
        check(count.get() == 9, "Nested commands, aliases or arguments failed; received " + count.get());
        boolean denied = false;
        try {
            dispatch("llprobe admin denied");
        } catch (org.bukkit.command.CommandException expected) {
            denied = true;
        }
        check(denied && count.get() == 9, "Denied command was not rejected");
        dispatch("llprobe");
        dispatch("llprobe admin help 1");
        check(count.get() == 9, "Unexpected executor ran");

        check(getServer().getCommandMap().getCommand("a-rollback") == null,
                "Partial registration was not rolled back");

        CommandAPI.unregister("llp", false);
        CommandAPI.unregister("litelibsmoke:llp", false);
        new CommandAPICommand("llp").executes((sender, args) -> { count.incrementAndGet(); }).register(this);
        commands.close();
        commands.close();
        getServer().getScheduler().runTaskLater(this, this::verifyAfterRebuild, 10L);
    }

    private void verifyAfterRebuild() {
        try {
            check(getServer().getCommandMap().getCommand("llprobe") == null, "Root was not removed");
            check(getServer().getCommandMap().getCommand("litelibsmoke:llprobe") == null, "Namespaced root was not removed");
            dispatch("llp");
            check(count.get() == 10, "Cleanup removed a replacement command");
            CommandAPI.unregister("llp", false);
            CommandAPI.unregister("litelibsmoke:llp", false);
            check(getServer().getCommandMap().getCommand("llauto") != null, "Automatic command is missing");
            var liteLib = getServer().getPluginManager().getPlugin("LiteLib");
            getServer().getGlobalRegionScheduler().runDelayed(liteLib, task -> finishAfterDisable(), 10L);
            getServer().getPluginManager().disablePlugin(this);
        } catch (Throwable failure) {
            fail(failure);
        }
    }

    private void finishAfterDisable() {
        try {
            check(getServer().getCommandMap().getCommand("llauto") == null, "Disable did not unregister commands");
            automatic.close();
            Files.createDirectories(getDataFolder().toPath());
            Files.writeString(getDataFolder().toPath().resolve("result.txt"), "ok\n");
            getLogger().info("LITELIB_SMOKE_OK: YAML/Java libraries, shared identity, AutoReg, configuration, command tree and cleanup verified");
            getServer().shutdown();
        } catch (Throwable failure) {
            fail(failure);
        }
    }

    private void dispatch(String command) {
        getServer().dispatchCommand(getServer().getConsoleSender(), command);
    }

    public void recordEcho(int amount) {
        count.addAndGet(amount);
    }

    private static void expectIllegalState(Runnable action, String message) {
        boolean rejected = false;
        try {
            action.run();
        } catch (IllegalStateException expected) {
            rejected = true;
        }
        check(rejected, message);
    }

    private void fail(Throwable failure) {
        getLogger().log(Level.SEVERE, "LITELIB_SMOKE_FAILED", failure);
        getServer().shutdown();
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    @CommandInfo(name = "llauto")
    public static final class Automatic extends AbstractMainCommand<SmokePlugin> {
        public Automatic(SmokePlugin plugin) {
            super(plugin);
        }

        protected void configure(CommandAPICommand command) {
            command.executes((sender, args) -> { });
        }
    }

    @CommandInfo(name = "llretry")
    public static final class RetryMain extends AbstractMainCommand<SmokePlugin> {
        private int attempts;

        public RetryMain(SmokePlugin plugin) {
            super(plugin, "io.github.witch.litelib.smoke");
        }

        @Override
        protected BaseCommand createCommand(Class<? extends BaseCommand> type) {
            if (attempts++ == 0) register();
            if (attempts == 2) close();
            return super.createCommand(type);
        }
    }

    @CommandInfo(name = "leaf", parent = RetryMain.class)
    public static final class RetryLeaf extends BaseCommand {
        protected void configure(CommandAPICommand command) {
            command.executes((sender, args) -> { });
        }
    }

    @CommandInfo(name = "llbad")
    public static final class BadMain extends AbstractMainCommand<SmokePlugin> {
        public BadMain(SmokePlugin plugin) {
            super(plugin);
        }
    }

    @CommandInfo(name = "bad", parent = BadMain.class)
    public static final class BadLeaf extends BaseCommand {
        protected void configure(CommandAPICommand command) {
            command.withArguments(new GreedyStringArgument("first"), new StringArgument("second"))
                    .executes((sender, args) -> { });
        }
    }

    @CommandInfo(name = "ll-wrong-factory")
    public static final class WrongFactoryMain extends AbstractMainCommand<SmokePlugin> {
        public WrongFactoryMain(SmokePlugin plugin) {
            super(plugin);
        }

        @Override
        protected BaseCommand createCommand(Class<? extends BaseCommand> type) {
            return new SubstituteRoot();
        }
    }

    @CommandInfo(name = "requested", parent = WrongFactoryMain.class)
    public static class RequestedLeaf extends BaseCommand {
    }

    @CommandInfo(name = "ll-substitute")
    public static final class SubstituteRoot extends RequestedLeaf {
    }

    @CommandInfo(name = "a-rollback")
    public static final class RollbackGood extends BaseCommand {
        protected void configure(CommandAPICommand command) {
            command.executes((sender, args) -> { });
        }
    }

    @CommandInfo(name = "z-rollback")
    public static final class RollbackBad extends BaseCommand {
        protected void configure(CommandAPICommand command) {
            command.withArguments(new GreedyStringArgument("first"), new StringArgument("second"))
                    .executes((sender, args) -> { });
        }
    }
}
