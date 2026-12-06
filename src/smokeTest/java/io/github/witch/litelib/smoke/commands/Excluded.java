package io.github.witch.litelib.smoke.commands;

import io.github.witch.litelib.command.BaseCommand;
import io.github.witch.litelib.command.CommandInfo;

@CommandInfo(name = "excluded", parent = Root.class)
public final class Excluded extends BaseCommand {
    public Excluded() {
        throw new AssertionError("The custom discovery filter must run before construction");
    }
}
