package io.github.witch.litelib.config;

import java.nio.file.Path;

/** A configuration operation failed; the original cause and affected path are retained. */
public final class ConfigException extends RuntimeException {
    private final Path path;

    ConfigException(String operation, Path path, Throwable cause) {
        super("Could not " + operation + " configuration " + path + ": " + cause.getMessage(), cause);
        this.path = path;
    }

    public Path path() {
        return path;
    }
}
