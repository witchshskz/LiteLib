package io.github.witch.litelib.autoreg;

import java.util.List;
import java.util.function.Consumer;

/** Owns a registration batch and releases its objects in reverse order, once. */
public final class Registration<T> implements AutoCloseable {
    private final List<T> instances;
    private final Consumer<T> unregister;
    private boolean closed;

    Registration(List<T> instances, Consumer<T> unregister) {
        this.instances = List.copyOf(instances);
        this.unregister = unregister;
    }

    public List<T> instances() {
        return instances;
    }

    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        RuntimeException failure = null;
        for (int i = instances.size() - 1; i >= 0; i--) {
            try {
                unregister.accept(instances.get(i));
            } catch (RuntimeException e) {
                if (failure == null) {
                    failure = new IllegalStateException("Could not release every AutoReg registration");
                }
                failure.addSuppressed(e);
            }
        }
        if (failure != null) {
            throw failure;
        }
    }
}
