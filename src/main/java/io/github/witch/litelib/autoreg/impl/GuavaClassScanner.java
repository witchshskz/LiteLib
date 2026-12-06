package io.github.witch.litelib.autoreg.impl;

import com.google.common.reflect.ClassPath;
import io.github.witch.litelib.autoreg.ClassScanner;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/** NixArena's classloader-wide scanner, using the Guava supplied by Paper. */
public final class GuavaClassScanner implements ClassScanner {
    private static final GuavaClassScanner INSTANCE = new GuavaClassScanner();

    private GuavaClassScanner() {
    }

    public static GuavaClassScanner getInstance() {
        return INSTANCE;
    }

    @Override
    public Set<Class<?>> scan(ClassLoader loader, Collection<String> packages) {
        if (packages.isEmpty()) return Set.of();
        try {
            var classPath = ClassPath.from(loader);
            var names = new java.util.TreeSet<String>();
            for (String packageName : packages) {
                classPath.getTopLevelClassesRecursive(packageName).forEach(info -> names.add(info.getName()));
            }
            var classes = new LinkedHashSet<Class<?>>();
            for (String name : names) {
                try {
                    classes.add(Class.forName(name, false, loader));
                } catch (ClassNotFoundException | LinkageError e) {
                    throw new IllegalStateException("Could not load AutoReg candidate " + name, e);
                }
            }
            return Collections.unmodifiableSet(classes);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not build the classpath for AutoReg", e);
        }
    }
}
