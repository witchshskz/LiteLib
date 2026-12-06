package io.github.witch.litelib.autoreg;

import java.util.Collection;
import java.util.Set;

/** Discovers classes without initializing them. */
@FunctionalInterface
public interface ClassScanner {
    Set<Class<?>> scan(ClassLoader loader, Collection<String> packages);
}
