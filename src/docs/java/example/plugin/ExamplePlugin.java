package example.plugin;

import dev.jorel.commandapi.CommandAPICommand;
import io.github.witch.litelib.command.CommandRegistry;
import org.bukkit.plugin.java.JavaPlugin;

public final class ExamplePlugin extends JavaPlugin {
    private CommandRegistry commands;

    @Override
    public void onEnable() {
        commands = new CommandRegistry(this)
                .addRoot(new CommandAPICommand("example")
                        .executesPlayer((player, args) -> {
                            player.sendMessage("Hello from LiteLib");
                        }))
                .register();
    }

    @Override
    public void onDisable() {
        if (commands != null) commands.close();
    }
}
