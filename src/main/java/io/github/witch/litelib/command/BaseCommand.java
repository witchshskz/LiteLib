package io.github.witch.litelib.command;

import dev.jorel.commandapi.CommandAPICommand;

/**
 * One annotated command node. Constructors have no registration side effects.
 * Override configure to add native CommandAPI arguments, suggestions, requirements
 * and executors. Literal children and metadata belong to CommandInfo and the registry.
 */
public abstract class BaseCommand {
    protected void configure(CommandAPICommand command) {
    }
}
