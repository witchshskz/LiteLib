package io.github.witch.litelib.autoreg.impl;

import io.github.witch.litelib.autoreg.ClassScanner;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarFile;

/** Scans only the anchor's JAR or classes directory, including static nested classes. */
public final class PluginClassScanner implements ClassScanner {
    private final Class<?> anchor;

    public PluginClassScanner(Class<?> anchor) {
        this.anchor = Objects.requireNonNull(anchor, "anchor");
    }

    @Override
    public Set<Class<?>> scan(ClassLoader loader, Collection<String> packageNames) {
        if (loader != anchor.getClassLoader()) {
            throw new IllegalArgumentException("Use the anchor's own classloader with PluginClassScanner");
        }
        var prefixes = packagePrefixes(packageNames);
        var source = anchor.getProtectionDomain().getCodeSource();
        if (source == null || !"file".equals(source.getLocation().getProtocol())) {
            throw new IllegalArgumentException("Anchor must come from a local JAR or classes directory: " + anchor.getName());
        }
        var names = new TreeSet<String>();
        try {
            Path location = Path.of(source.getLocation().toURI());
            if (Files.isDirectory(location)) {
                for (String prefix : prefixes) {
                    Path directory = location.resolve(prefix);
                    if (!Files.isDirectory(directory)) continue;
                    try (var files = Files.walk(directory)) {
                        files.filter(Files::isRegularFile).forEach(file ->
                                addClassName(names, location.relativize(file).toString().replace('\\', '/'), prefixes));
                    }
                }
            } else {
                try (var jar = new JarFile(location.toFile())) {
                    jar.stream().filter(entry -> !entry.isDirectory()).forEach(entry ->
                            addClassName(names, entry.getName(), prefixes));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not scan classes belonging to " + anchor.getName(), e);
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("Invalid code source for " + anchor.getName(), e);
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
    }

    private static List<String> packagePrefixes(Collection<String> packageNames) {
        Objects.requireNonNull(packageNames, "packageNames");
        if (packageNames.isEmpty()) return List.of();
        return packageNames.stream().map(name -> {
            if (name == null || !name.matches("[A-Za-z_$][A-Za-z0-9_$]*(\\.[A-Za-z_$][A-Za-z0-9_$]*)*")) {
                throw new IllegalArgumentException("Invalid package name: " + name);
            }
            return name.replace('.', '/') + '/';
        }).distinct().sorted().toList();
    }

    private static void addClassName(TreeSet<String> names, String path, List<String> prefixes) {
        if (path.endsWith(".class") && !path.endsWith("package-info.class")
                && prefixes.stream().anyMatch(path::startsWith)) {
            names.add(path.substring(0, path.length() - 6).replace('/', '.'));
        }
    }
}
