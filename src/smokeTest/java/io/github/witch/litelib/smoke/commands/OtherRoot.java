package io.github.witch.litelib.smoke.commands;

import io.github.witch.litelib.command.AbstractMainCommand;
import io.github.witch.litelib.command.CommandInfo;
import io.github.witch.litelib.smoke.SmokePlugin;

@CommandInfo(name = "ll-other-root")
public final class OtherRoot extends AbstractMainCommand<SmokePlugin> {
    public OtherRoot(SmokePlugin plugin) {
        super(plugin);
        throw new AssertionError("Scanning Root must not construct another main command");
    }
}
