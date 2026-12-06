package io.github.witch.litelib.autoreg;

import java.util.Objects;

/** Convenience handler with a fixed target type. */
public abstract class AbstractRegisterHandler<T> implements RegisterHandler<T> {
    private final Class<T> type;

    protected AbstractRegisterHandler(Class<T> type) {
        this.type = Objects.requireNonNull(type, "type");
    }

    @Override
    public final Class<T> targetType() {
        return type;
    }
}
