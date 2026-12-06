package io.github.witch.litelib.config;

import java.io.IOException;
import java.io.InputStream;

/** Supplies bundled defaults. Return null when absent; the manager closes returned streams. */
@FunctionalInterface
public interface ConfigResources {
    InputStream open(String name) throws IOException;
}
