package io.github.witch.litelib.command;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/** Selects descendants using annotation metadata before AutoReg constructs any instances. */
final class MainCommandScope {
    private MainCommandScope() {
    }

    static Predicate<Class<?>> descendantsOf(Class<? extends BaseCommand> root) {
        Objects.requireNonNull(root, "root");
        var info = root.getDeclaredAnnotation(CommandInfo.class);
        if (info == null || info.parent() != BaseCommand.class) {
            throw new IllegalArgumentException("Main command must declare a root @CommandInfo: " + root.getName());
        }
        return candidate -> belongsTo(candidate, root);
    }

    private static boolean belongsTo(Class<?> candidate, Class<? extends BaseCommand> root) {
        if (candidate == root || !BaseCommand.class.isAssignableFrom(candidate)) return false;
        Set<Class<?>> visited = new HashSet<>();
        for (Class<?> current = candidate; visited.add(current); ) {
            var info = current.getDeclaredAnnotation(CommandInfo.class);
            if (info == null || info.parent() == BaseCommand.class) return false;
            if (info.parent() == root) return true;
            current = info.parent();
        }
        return false;
    }
}
