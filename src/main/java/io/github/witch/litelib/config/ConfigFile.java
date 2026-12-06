package io.github.witch.litelib.config;

import org.bukkit.configuration.file.YamlConfiguration;

import java.nio.file.Path;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * A stable handle bound to one manager and one file. Snapshots are detached;
 * modifying a snapshot has no effect until explicitly saved through this handle.
 */
public final class ConfigFile {
    private final ConfigManager manager;
    private final String name;
    private final Path path;
    final Consumer<? super YamlConfiguration> validator;
    String document;

    ConfigFile(ConfigManager manager, String name, Path path, Consumer<? super YamlConfiguration> validator) {
        this.manager = manager;
        this.name = name;
        this.path = path;
        this.validator = validator;
    }

    public String name() {
        return name;
    }

    public Path path() {
        return path;
    }

    /** Returns an independently mutable copy, including Bukkit values and parsed comments. */
    public YamlConfiguration snapshot() {
        return manager.snapshot(this);
    }

    /** Replaces the cached document only after the disk contents pass parsing and validation. */
    public void reload() {
        manager.reload(this);
    }

    /** Edits a fresh copy, validates it, writes it, then publishes it. Failed edits are discarded. */
    public void save(Consumer<? super YamlConfiguration> editor) {
        manager.save(this, Objects.requireNonNull(editor, "editor"));
    }

    /** Commits a caller-owned document to this file; no inverse object-to-filename lookup is used. */
    public void save(YamlConfiguration contents) {
        Objects.requireNonNull(contents, "contents");
        manager.saveDocument(this, contents::saveToString);
    }
}
