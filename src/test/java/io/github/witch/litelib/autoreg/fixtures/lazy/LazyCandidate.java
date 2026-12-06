package io.github.witch.litelib.autoreg.fixtures.lazy;

public final class LazyCandidate {
    static {
        System.setProperty("litelib.test.class-initialized", "true");
    }
}
