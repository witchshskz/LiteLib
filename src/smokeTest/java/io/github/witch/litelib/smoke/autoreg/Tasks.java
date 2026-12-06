package io.github.witch.litelib.smoke.autoreg;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

public final class Tasks {
    @Retention(RetentionPolicy.RUNTIME)
    public @interface Mark {
    }

    public interface Task {
    }

    @Mark
    public static final class First implements Task {
    }

    @Mark
    public static final class Second implements Task {
    }
}
