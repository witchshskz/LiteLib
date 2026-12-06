package io.github.witch.litelib.smoke.commands;

import io.github.witch.litelib.command.BaseCommand;
import io.github.witch.litelib.command.CommandInfo;

@CommandInfo(name = "child", parent = OtherRoot.class)
public final class OtherChild extends BaseCommand {
    public OtherChild() {
        throw new AssertionError("Scanning Root must not construct another root's descendants");
    }
}
