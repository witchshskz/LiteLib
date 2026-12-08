package example.plugin.command;

import dev.jorel.commandapi.CommandAPICommand;
import dev.jorel.commandapi.arguments.IntegerArgument;
import io.github.witch.litelib.command.BaseCommand;
import io.github.witch.litelib.command.CommandInfo;

@CommandInfo(name = "hello", parent = MainCommand.class, description = "Send a greeting", usage = "<count>")
public final class HelloCommand extends BaseCommand {
    @Override
    protected void configure(CommandAPICommand command) {
        command.withArguments(new IntegerArgument("count", 1, 10))
                .executesPlayer((player, args) -> {
                    int count = (Integer) args.get("count");
                    for (int i = 0; i < count; i++) player.sendMessage("Hello");
                });
    }
}
