package io.github.witch.litelib.smoke.commands;

import dev.jorel.commandapi.CommandAPICommand;
import dev.jorel.commandapi.executors.CommandExecutor;
import io.github.witch.litelib.command.BaseCommand;
import io.github.witch.litelib.command.CommandInfo;

@CommandInfo(name = "denied", parent = Admin.class, description = "HIDDEN_SECRET")
public final class Denied extends BaseCommand {
    @Override
    protected void configure(CommandAPICommand command) {
        command.withRequirement(sender -> false).executes((CommandExecutor) (sender, args) -> {
            throw new AssertionError("A denied command was executed");
        });
    }
}
