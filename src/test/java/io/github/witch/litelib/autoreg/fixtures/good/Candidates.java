package io.github.witch.litelib.autoreg.fixtures.good;

import io.github.witch.litelib.autoreg.fixtures.Marker;
import io.github.witch.litelib.autoreg.fixtures.Task;

public final class Candidates {
    @Marker
    public static final class First implements Task {
    }

    @Marker
    public static final class Second implements Task {
    }

    @Marker
    public abstract static class AbstractTask implements Task {
    }

    @Marker
    public static final class WrongType {
        public WrongType() {
            throw new AssertionError("Wrong-type candidate must never be constructed");
        }
    }

    public static final class Unannotated implements Task {
        public Unannotated() {
            throw new AssertionError("Unannotated candidate must never be constructed");
        }
    }
}
