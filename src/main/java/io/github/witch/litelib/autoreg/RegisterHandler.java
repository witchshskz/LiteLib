package io.github.witch.litelib.autoreg;

/** A typed registration handler; override unregister when registration owns mutable state. */
public interface RegisterHandler<T> {
    Class<T> targetType();

    void register(T instance);

    /** Reverses registration, including a partially failed register call. Stateless handlers may keep this empty. */
    default void unregister(T instance) {
    }

    default boolean canHandle(Class<?> type) {
        return targetType().isAssignableFrom(type);
    }
}
