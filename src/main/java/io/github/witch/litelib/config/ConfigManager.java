package io.github.witch.litelib.config;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ConcurrentModificationException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Plugin-scoped YAML ownership, validated reloads and explicit saves. Mutations are
 * serialized per manager and run on the calling thread. No scheduler or global cache
 * is created. Validators only inspect detached candidates; their edits are not
 * committed. Resource, validation and edit callbacks must not re-enter mutations.
 */
public final class ConfigManager {
    private static final Consumer<YamlConfiguration> ACCEPT_ALL = configuration -> { };

    private final Path directory;
    private final ConfigResources resources;
    private final Map<String, ConfigFile> files = new LinkedHashMap<>();
    private boolean changing;

    public ConfigManager(JavaPlugin plugin) {
        this(Objects.requireNonNull(plugin, "plugin").getDataFolder().toPath(), plugin::getResource);
    }

    /** The supplied directory is trusted as the root; nested symbolic links are rejected. */
    public ConfigManager(Path directory, ConfigResources resources) {
        this.resources = Objects.requireNonNull(resources, "resources");
        Path requested = Objects.requireNonNull(directory, "directory").toAbsolutePath().normalize();
        try {
            Files.createDirectories(requested);
            this.directory = requested.toRealPath();
        } catch (IOException e) {
            throw new ConfigException("open directory for", requested, e);
        }
    }

    /** Loads an existing file, or creates it from a bundled resource. Missing defaults are an error. */
    public ConfigFile load(String name) {
        return load(name, ACCEPT_ALL);
    }

    public ConfigFile load(String name, Consumer<? super YamlConfiguration> validator) {
        return open(name, validator, false);
    }

    /** Like load, but permits an empty document when neither a file nor a bundled resource exists. */
    public ConfigFile create(String name) {
        return create(name, ACCEPT_ALL);
    }

    public ConfigFile create(String name, Consumer<? super YamlConfiguration> validator) {
        return open(name, validator, true);
    }

    public synchronized ConfigFile get(String name) {
        String key = normalizeName(name);
        ConfigFile file = files.get(key);
        if (file == null) throw new IllegalStateException("Configuration is not loaded: " + key);
        return file;
    }

    public synchronized boolean isLoaded(String name) {
        return files.containsKey(normalizeName(name));
    }

    public synchronized List<String> names() {
        return List.copyOf(files.keySet());
    }

    /** Reads and validates all registered files before changing any cached document. */
    public void reloadAll() {
        change("reload all", directory, () -> {
            var candidates = new LinkedHashMap<ConfigFile, String>();
            for (ConfigFile file : files.values()) {
                candidates.put(file, readValidated(file, "reload"));
            }
            candidates.forEach((file, document) -> file.document = document);
            return null;
        });
    }

    private ConfigFile open(String name, Consumer<? super YamlConfiguration> validator, boolean allowEmpty) {
        String key = normalizeName(name);
        Objects.requireNonNull(validator, "validator");
        Path path = directory.resolve(key);
        return change("load", path, () -> {
            if (files.containsKey(key)) {
                throw new IllegalStateException("Configuration is already loaded; use get: " + key);
            }
            var file = new ConfigFile(this, key, path, validator);
            checkPath(path);
            if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
                for (ConfigFile registered : files.values()) {
                    if (Files.isRegularFile(registered.path(), LinkOption.NOFOLLOW_LINKS)
                            && Files.isSameFile(registered.path(), path)) {
                        throw new IllegalStateException("Configuration file is already registered as " + registered.name());
                    }
                }
            }
            String document;
            if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
                document = readValidated(file, "load");
            } else {
                try (var input = resources.open(key)) {
                    if (input == null) {
                        if (!allowEmpty) throw new NoSuchFileException(path.toString(), null, "No file or bundled default");
                        document = "";
                    } else {
                        document = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(input.readAllBytes())).toString();
                    }
                }
                validate(file, document, "load");
                try {
                    write(file.path(), document, false);
                } catch (FileAlreadyExistsException racedCreation) {
                    document = readValidated(file, "load");
                }
            }
            file.document = document;
            files.put(key, file);
            return file;
        });
    }

    YamlConfiguration snapshot(ConfigFile file) {
        String document;
        synchronized (this) {
            requireOwned(file);
            document = file.document;
        }
        try {
            return parse(document, false);
        } catch (InvalidConfigurationException | RuntimeException e) {
            throw new ConfigException("read snapshot of", file.path(), e);
        }
    }

    void reload(ConfigFile file) {
        change("reload", file.path(), () -> {
            requireOwned(file);
            file.document = readValidated(file, "reload");
            return null;
        });
    }

    void save(ConfigFile file, Consumer<? super YamlConfiguration> editor) {
        saveDocument(file, () -> {
            YamlConfiguration candidate = snapshot(file);
            editor.accept(candidate);
            return candidate.saveToString();
        });
    }

    void saveDocument(ConfigFile file, Supplier<String> contents) {
        change("save", file.path(), () -> {
            requireOwned(file);
            String document = contents.get();
            validate(file, document, "save");
            if (!read(file.path()).equals(file.document)) {
                throw new ConcurrentModificationException("File changed on disk; reload it before saving");
            }
            write(file.path(), document, true);
            file.document = document;
            return null;
        });
    }

    private String readValidated(ConfigFile file, String operation) {
        try {
            String document = read(file.path());
            validate(file, document, operation);
            return document;
        } catch (IOException e) {
            throw new ConfigException(operation, file.path(), e);
        }
    }

    private static void validate(ConfigFile file, String document, String operation) {
        try {
            file.validator.accept(parse(document, true));
        } catch (InvalidConfigurationException | RuntimeException e) {
            throw new ConfigException(operation, file.path(), e);
        }
    }

    private static YamlConfiguration parse(String document, boolean strict) throws InvalidConfigurationException {
        if (strict) {
            var options = new LoaderOptions();
            options.setAllowDuplicateKeys(false);
            options.setMaxAliasesForCollections(Integer.MAX_VALUE);
            options.setCodePointLimit(Integer.MAX_VALUE);
            options.setNestingDepthLimit(100);
            new Yaml(new SafeConstructor(options)).load(document);
        }
        var yaml = new YamlConfiguration();
        yaml.options().parseComments(true);
        yaml.loadFromString(document);
        return yaml;
    }

    private String read(Path path) throws IOException {
        checkPath(path);
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Configuration is missing or is not a regular file: " + path);
        }
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private void write(Path path, String document, boolean replace) throws IOException {
        checkPath(path);
        Files.createDirectories(path.getParent());
        checkPath(path);
        Path temporary = Files.createTempFile(path.getParent(), ".litelib-", ".tmp");
        try {
            Files.writeString(temporary, document, StandardCharsets.UTF_8);
            checkPath(path);
            if (replace) {
                try {
                    Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
                }
            } else {
                Files.move(temporary, path);
            }
        } catch (IOException | RuntimeException | Error failure) {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    private void checkPath(Path path) throws IOException {
        if (!path.startsWith(directory)) throw new IOException("Configuration path escapes the data directory: " + path);
        if (!directory.toRealPath().equals(directory)) throw new IOException("Configuration data directory was replaced by a link: " + directory);
        Path current = directory;
        for (Path segment : directory.relativize(path)) {
            current = current.resolve(segment);
            if (Files.isSymbolicLink(current)) throw new IOException("Symbolic links are not allowed in configuration paths: " + current);
            if (Files.exists(current, LinkOption.NOFOLLOW_LINKS) && !current.toRealPath().startsWith(directory)) {
                throw new IOException("Configuration path resolves outside the data directory: " + current);
            }
        }
    }

    private void requireOwned(ConfigFile file) {
        if (files.get(file.name()) != file) throw new IllegalArgumentException("Configuration belongs to another manager: " + file.name());
    }

    private synchronized <T> T change(String operation, Path path, Operation<T> action) {
        if (changing) throw new IllegalStateException("Configuration mutations cannot be nested in resource, validation or edit callbacks");
        changing = true;
        try {
            return action.run();
        } catch (ConfigException e) {
            throw e;
        } catch (Exception e) {
            throw new ConfigException(operation, path, e);
        } finally {
            changing = false;
        }
    }

    private static String normalizeName(String name) {
        Objects.requireNonNull(name, "name");
        String normalized = name.replace('\\', '/');
        String lower = normalized.toLowerCase(Locale.ROOT);
        if (normalized.isBlank() || !normalized.equals(normalized.strip()) || normalized.contains(":")
                || (!lower.endsWith(".yml") && !lower.endsWith(".yaml"))) {
            throw new IllegalArgumentException("Expected a relative .yml or .yaml filename: " + name);
        }
        for (String segment : normalized.split("/", -1)) {
            if (segment.isBlank() || segment.equals(".") || segment.equals("..")) {
                throw new IllegalArgumentException("Invalid configuration path: " + name);
            }
        }
        Path path = Path.of(normalized);
        if (path.isAbsolute()) throw new IllegalArgumentException("Configuration path must be relative: " + name);
        return path.toString().replace('\\', '/');
    }

    @FunctionalInterface
    private interface Operation<T> {
        T run() throws Exception;
    }
}
