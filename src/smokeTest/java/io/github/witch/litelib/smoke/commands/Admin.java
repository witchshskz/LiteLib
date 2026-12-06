package io.github.witch.litelib.smoke.commands;

import io.github.witch.litelib.command.BaseCommand;
import io.github.witch.litelib.command.CommandInfo;

@CommandInfo(name = "admin", aliases = "a", parent = Root.class, permission = "smoke.admin", description = "Nested group")
public final class Admin extends BaseCommand {
}
