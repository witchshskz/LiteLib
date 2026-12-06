package io.github.witch.litelib.smoke.commands;

import dev.jorel.commandapi.CommandAPICommand;
import dev.jorel.commandapi.arguments.IntegerArgument;
import io.github.witch.litelib.command.BaseCommand;
import io.github.witch.litelib.command.CommandInfo;

import java.util.function.IntConsumer;

@CommandInfo(name = "echo", aliases = "say", parent = Admin.class, permission = "smoke.echo",
        description = "Typed argument with constructor injection", usage = "<amount>")
public final class Echo extends BaseCommand {
    private final IntConsumer counter;

    public Echo(IntConsumer counter) {
        this.counter = counter;
    }

    @Override
    protected void configure(CommandAPICommand command) {
        command.withArguments(new IntegerArgument("amount", 1, 10))
                .executes((sender, args) -> { counter.accept((Integer) args.get("amount")); });
    }
}
