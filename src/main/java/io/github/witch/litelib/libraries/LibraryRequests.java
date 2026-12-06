package io.github.witch.litelib.libraries;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.jar.JarFile;

/** Collects opt-in declarations before Paper creates the shared classpath. */
public final class LibraryRequests {
    public static final String YAML_RESOURCE = "META-INF/litelib/libraries.yml";
    public static final String EXTRA_SOURCES_PROPERTY = "litelib.plugin-sources";
    private static final String SERVICE_RESOURCE = "META-INF/services/" + LibraryDeclaration.class.getName();

    private LibraryRequests() {
    }

    /** Reads the plugin directory and extra plugin sources passed through Paper's command line. */
    public static LibraryPlan collect(Path pluginsDirectory, Path liteLibJar, LibraryPlan defaults) {
        return collect(pluginsDirectory, liteLibJar, defaults,
                List.of(ProcessHandle.current().info().arguments().orElse(new String[0])),
                Pattern.compile(Pattern.quote(File.pathSeparator))
                        .splitAsStream(System.getProperty(EXTRA_SOURCES_PROPERTY, ""))
                        .filter(value -> !value.isBlank()).map(Path::of).toList());
    }

    static LibraryPlan collect(Path pluginsDirectory, Path liteLibJar, LibraryPlan defaults, List<String> arguments) {
        return collect(pluginsDirectory, liteLibJar, defaults, arguments, List.of());
    }

    static LibraryPlan collect(Path pluginsDirectory, Path liteLibJar, LibraryPlan defaults, List<String> arguments,
                               Collection<Path> additionalSources) {
        var plan = LibraryPlan.builder().include(defaults);
        try {
            var sources = new TreeSet<Path>();
            addDirectory(sources, pluginsDirectory);
            for (Path path : additionalSources) {
                if (Files.isDirectory(path)) addDirectory(sources, path);
                else sources.add(path.toRealPath());
            }
            addCommandLineSources(sources, arguments);
            Path ownSource = liteLibJar.toRealPath();
            for (Path path : sources) {
                if (!path.equals(ownSource)) includeJar(plan, path);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not discover LiteLib requests in " + pluginsDirectory, e);
        }
        return plan.build();
    }

    private static void addDirectory(Collection<Path> sources, Path directory) throws IOException {
        try (var files = Files.list(directory)) {
            for (Path file : files.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar")).toList()) {
                sources.add(file.toRealPath());
            }
        }
    }

    private static void addCommandLineSources(Collection<Path> sources, List<String> arguments) throws IOException {
        Set<String> jars = Set.of("add-plugin", "add-extra-plugin-jar");
        Set<String> directories = Set.of("add-plugin-dir", "add-extra-plugin-dir");
        for (int i = 0; i < arguments.size(); i++) {
            String argument = arguments.get(i);
            if (argument.equals("--")) break;
            if (!argument.startsWith("-")) continue;
            String option = argument.replaceFirst("^-{1,2}", "");
            int separator = option.indexOf('=');
            String key = separator >= 0 ? option.substring(0, separator) : option;
            if (!jars.contains(key) && !directories.contains(key)) continue;
            String value;
            if (separator >= 0) {
                value = option.substring(separator + 1);
            } else if (++i < arguments.size()) {
                value = arguments.get(i);
            } else {
                throw new IllegalArgumentException("Missing value for Paper option " + argument);
            }
            if (value.isBlank()) throw new IllegalArgumentException("Empty path for Paper option " + key);
            Path path = Path.of(value);
            if (directories.contains(key)) addDirectory(sources, path);
            else sources.add(path.toRealPath());
        }
    }

    private static void includeJar(LibraryPlan.Builder plan, Path path) {
        try (var jar = new JarFile(path.toFile())) {
            var yaml = jar.getJarEntry(YAML_RESOURCE);
            if (yaml != null) {
                try (var reader = new InputStreamReader(jar.getInputStream(yaml), StandardCharsets.UTF_8)) {
                    plan.include(LibraryPlan.readYaml(reader));
                }
            }
            if (jar.getJarEntry(SERVICE_RESOURCE) != null) {
                try (var loader = new URLClassLoader(new URL[] {path.toUri().toURL()}, LibraryDeclaration.class.getClassLoader())) {
                    var providers = ServiceLoader.load(LibraryDeclaration.class, loader).stream()
                            .sorted(Comparator.comparing(provider -> provider.type().getName())).toList();
                    for (var provider : providers) {
                        var source = provider.type().getProtectionDomain().getCodeSource();
                        if (source == null || !source.getLocation().equals(path.toUri().toURL())) {
                            throw new IllegalArgumentException("Library declarer must belong to its declaring JAR: " + provider.type().getName());
                        }
                        provider.get().declare(plan);
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read library declarations in " + path, e);
        } catch (RuntimeException | ServiceConfigurationError e) {
            throw new IllegalStateException("Invalid LiteLib library declarations in " + path + ": " + e.getMessage(), e);
        }
    }
}
