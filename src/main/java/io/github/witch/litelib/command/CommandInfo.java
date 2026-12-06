package io.github.witch.litelib.command;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Describes one literal node; BaseCommand as parent marks a root. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface CommandInfo {
    String name();

    Class<? extends BaseCommand> parent() default BaseCommand.class;

    String description() default "";

    String permission() default "";

    String[] aliases() default {};

    String[] usage() default {};
}
