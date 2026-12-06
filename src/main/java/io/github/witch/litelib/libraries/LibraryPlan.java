package io.github.witch.litelib.libraries;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.Reader;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Immutable, validated Maven declarations, shared by the YAML and Java interfaces. */
public record LibraryPlan(List<String> libraries, Map<String, String> repositories, Set<String> exclusions) {
    public LibraryPlan {
        var uniqueLibraries = new LinkedHashMap<String, String>();
        for (String coordinates : libraries) {
            String key = Builder.artifactKey(coordinates);
            String normalized = Builder.normalizedCoordinates(coordinates);
            String previous = uniqueLibraries.putIfAbsent(key, normalized);
            if (previous != null && !previous.equals(normalized)) {
                throw new IllegalArgumentException("Conflicting shared library versions: " + previous + " and " + coordinates);
            }
        }
        libraries = List.copyOf(uniqueLibraries.values());
        repositories = Collections.unmodifiableMap(new LinkedHashMap<>(repositories));
        exclusions = Collections.unmodifiableSet(new LinkedHashSet<>(exclusions));
        repositories.forEach(Builder::validateRepository);
        exclusions.forEach(Builder::validateExclusion);
    }

    public static Builder builder() {
        return new Builder();
    }

    /** Reads libraries (list), repositories (id-to-URL map), and exclusions (group:artifact list). */
    public static LibraryPlan readYaml(Reader reader) {
        var options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        Object document = new Yaml(new SafeConstructor(options)).load(Objects.requireNonNull(reader, "reader"));
        if (!(document instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException("Library YAML must contain a mapping");
        }
        for (Object key : map.keySet()) {
            if (!Set.of("libraries", "repositories", "exclusions").contains(key)) {
                throw new IllegalArgumentException("Unknown library YAML key: " + key);
            }
        }
        var builder = builder();
        strings(map, "libraries").forEach(builder::library);
        strings(map, "exclusions").forEach(builder::exclude);
        if (map.containsKey("repositories")) {
            if (!(map.get("repositories") instanceof Map<?, ?> repositories)) {
                throw new IllegalArgumentException("repositories must be an id-to-URL mapping");
            }
            repositories.forEach((id, url) -> {
                if (!(id instanceof String name) || !(url instanceof String address)) {
                    throw new IllegalArgumentException("Repository IDs and URLs must be strings");
                }
                builder.repository(name, address);
            });
        }
        return builder.build();
    }

    private static List<String> strings(Map<?, ?> map, String key) {
        if (!map.containsKey(key)) {
            return List.of();
        }
        if (!(map.get(key) instanceof List<?> values)) {
            throw new IllegalArgumentException(key + " must be a list of strings");
        }
        var strings = new ArrayList<String>();
        for (Object value : values) {
            if (!(value instanceof String text)) {
                throw new IllegalArgumentException(key + " must contain strings");
            }
            strings.add(text);
        }
        return strings;
    }

    /** Collects declarations and rejects conflicting direct versions and repository definitions. */
    public static final class Builder {
        private final Map<String, String> libraries = new LinkedHashMap<>();
        private final Map<String, String> repositories = new LinkedHashMap<>();
        private final Set<String> exclusions = new LinkedHashSet<>();

        public Builder library(String coordinates) {
            String key = artifactKey(coordinates);
            coordinates = normalizedCoordinates(coordinates);
            String previous = libraries.putIfAbsent(key, coordinates);
            if (previous != null && !previous.equals(coordinates)) {
                throw new IllegalArgumentException("Conflicting shared library versions: " + previous + " and " + coordinates);
            }
            return this;
        }

        public Builder repository(String id, String url) {
            validateRepository(id, url);
            String previous = repositories.putIfAbsent(id, url);
            if (previous != null && !previous.equals(url)) {
                throw new IllegalArgumentException("Conflicting URLs for repository " + id + ": " + previous + " and " + url);
            }
            return this;
        }

        public Builder exclude(String coordinates) {
            validateExclusion(coordinates);
            exclusions.add(coordinates);
            return this;
        }

        public Builder include(LibraryPlan plan) {
            plan.libraries.forEach(this::library);
            plan.repositories.forEach(this::repository);
            plan.exclusions.forEach(this::exclude);
            return this;
        }

        public LibraryPlan build() {
            return new LibraryPlan(new ArrayList<>(libraries.values()), repositories, exclusions);
        }

        private static String artifactKey(String coordinates) {
            if (coordinates == null || !coordinates.matches("[^\\s:]+:[^\\s:]+:(?:[^\\s:]+:){0,2}[^\\s:]+")
                    || coordinates.contains("${")) {
                throw new IllegalArgumentException("Invalid Maven coordinates: " + coordinates);
            }
            String[] parts = coordinates.split(":");
            String version = parts[parts.length - 1];
            if (version.contains("[") || version.contains("(") || version.contains(",")
                    || version.equals("LATEST") || version.equals("RELEASE") || version.equals("+")) {
                throw new IllegalArgumentException("Shared libraries require a fixed version: " + coordinates);
            }
            return parts[0] + ':' + parts[1] + ':' + (parts.length > 3 ? parts[2] : "jar")
                    + ':' + (parts.length > 4 ? parts[3] : "");
        }

        private static String normalizedCoordinates(String coordinates) {
            String[] parts = coordinates.split(":");
            if (parts.length == 4 && parts[2].equals("jar")) {
                return parts[0] + ':' + parts[1] + ':' + parts[3];
            }
            return coordinates;
        }

        private static void validateRepository(String id, String url) {
            if (id == null || !id.matches("[A-Za-z0-9_.-]+") || id.equals("central")) {
                throw new IllegalArgumentException("Repository ID is invalid or reserved: " + id);
            }
            URI uri = URI.create(Objects.requireNonNull(url, "url"));
            if (!uri.isAbsolute() || !Set.of("https", "http", "file").contains(uri.getScheme())) {
                throw new IllegalArgumentException("Repository must be an absolute HTTP(S) or file URL: " + url);
            }
        }

        private static void validateExclusion(String coordinates) {
            if (coordinates == null || !coordinates.matches("[^\\s:]+:[^\\s:]+")) {
                throw new IllegalArgumentException("Invalid exclusion (expected group:artifact): " + coordinates);
            }
        }
    }
}
