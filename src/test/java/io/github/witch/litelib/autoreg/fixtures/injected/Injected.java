package io.github.witch.litelib.autoreg.fixtures.injected;

import io.github.witch.litelib.autoreg.fixtures.Marker;
import io.github.witch.litelib.autoreg.fixtures.Task;

@Marker
public final class Injected implements Task {
    public final String dependency;

    public Injected(String dependency) {
        this.dependency = dependency;
    }
}
