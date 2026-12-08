package example.plugin.command;

import example.plugin.ExamplePlugin;
import io.github.witch.litelib.command.AbstractMainCommand;
import io.github.witch.litelib.command.CommandInfo;

@CommandInfo(name = "tools", aliases = "tool", permission = "example.tools")
public final class MainCommand extends AbstractMainCommand<ExamplePlugin> {
    public MainCommand(ExamplePlugin plugin) {
        super(plugin);
    }
}
