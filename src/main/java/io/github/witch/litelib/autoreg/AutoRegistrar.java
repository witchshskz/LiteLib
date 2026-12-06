package io.github.witch.litelib.autoreg;

import io.github.witch.litelib.autoreg.impl.GuavaClassScanner;
import io.github.witch.litelib.autoreg.impl.PluginClassScanner;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * NixArena's scanner/filter/handler pipeline with deterministic discovery and reversible batches.
 */
public final class AutoRegistrar {
    private final ClassLoader classLoader;
    private final List<String> packages = new ArrayList<>();
    private final List<Predicate<Class<?>>> filters = new ArrayList<>();
    private ClassScanner scanner;

    public AutoRegistrar(ClassLoader classLoader) {
        this.classLoader = Objects.requireNonNull(classLoader, "classLoader");
        this.scanner = GuavaClassScanner.getInstance();
    }

    /**
     * Preferred for plugins: discover only classes packaged with the supplied plugin anchor.
     */
    public static AutoRegistrar create(Class<?> anchor) {
        Objects.requireNonNull(anchor, "anchor");
        return create(anchor.getClassLoader()).setScanner(new PluginClassScanner(anchor));
    }

    public static AutoRegistrar create(ClassLoader classLoader) {
        return new AutoRegistrar(classLoader);
    }

    /**
     * Uses the thread context loader. Shared-library callers should normally pass their own anchor.
     */
    public static AutoRegistrar create() {
        return create(Thread.currentThread().getContextClassLoader());
    }

    public AutoRegistrar addPackages(String... names) {
        for (String name : names) {
            validatePackage(name);
            if (!packages.contains(name)) packages.add(name);
        }
        return this;
    }

    public AutoRegistrar modifyPackages(Consumer<List<String>> modifier) {
        var replacement = new ArrayList<>(packages);
        modifier.accept(replacement);
        replacement.forEach(AutoRegistrar::validatePackage);
        packages.clear();
        packages.addAll(replacement.stream().distinct().toList());
        return this;
    }

    public AutoRegistrar setScanner(ClassScanner scanner) {
        this.scanner = Objects.requireNonNull(scanner, "scanner");
        return this;
    }

    public AutoRegistrar filter(Predicate<Class<?>> filter) {
        filters.add(Objects.requireNonNull(filter, "filter"));
        return this;
    }

    public AutoRegistrar modifyFilters(Consumer<List<Predicate<Class<?>>>> modifier) {
        var replacement = new ArrayList<>(filters);
        modifier.accept(replacement);
        replacement.forEach(filter -> Objects.requireNonNull(filter, "filter"));
        filters.clear();
        filters.addAll(replacement);
        return this;
    }

    public <T> List<T> discover(Class<T> targetType) {
        return discover(targetType, AutoRegistrar::tryNoArgConstruct);
    }

    /**
     * Constructs all matching objects before the caller validates or registers them.
     */
    public <T> List<T> discover(Class<T> targetType, Function<Class<? extends T>, ? extends T> factory) {
        return discover(targetType, factory, type -> true);
    }

    public <T> Registration<T> registerToHandler(RegisterHandler<T> handler) {
        return registerToHandler(handler, AutoRegistrar::tryNoArgConstruct);
    }

    /**
     * Keep the returned batch and close it when the owning plugin shuts down.
     */
    public <T> Registration<T> registerToHandler(RegisterHandler<T> handler,
                                                 Function<Class<? extends T>, ? extends T> factory) {
        Objects.requireNonNull(handler, "handler");
        var instances = discover(handler.targetType(), factory, handler::canHandle);
        var attempted = new ArrayList<T>();
        try {
            for (T instance : instances) {
                attempted.add(instance);
                handler.register(instance);
            }
        } catch (RuntimeException e) {
            try {
                new Registration<>(attempted, handler::unregister).close();
            } catch (RuntimeException cleanup) {
                e.addSuppressed(cleanup);
            }
            throw new IllegalStateException("AutoReg registration failed; attempted registrations were rolled back", e);
        }
        return new Registration<>(instances, handler::unregister);
    }

    private <T> List<T> discover(Class<T> targetType, Function<Class<? extends T>, ? extends T> factory,
                                 Predicate<Class<?>> accepts) {
        Objects.requireNonNull(targetType, "targetType");
        Objects.requireNonNull(factory, "factory");
        if (packages.isEmpty()) return List.of();
        var activeFilters = List.copyOf(filters);
        Collection<Class<?>> classes = scanner.scan(classLoader, List.copyOf(packages));
        var candidates = classes.stream().sorted(Comparator.comparing(Class::getName)).toList();
        var instances = new ArrayList<T>();
        for (Class<?> candidate : candidates) {
            if (!targetType.isAssignableFrom(candidate) || candidate.isInterface() || candidate.isSynthetic()
                    || Modifier.isAbstract(candidate.getModifiers()) || !accepts.test(candidate)
                    || activeFilters.stream().anyMatch(filter -> !filter.test(candidate))) {
                continue;
            }
            if (candidate.isMemberClass() && !Modifier.isStatic(candidate.getModifiers())) {
                throw new IllegalArgumentException("AutoReg candidate must be a static nested class: " + candidate.getName());
            }
            var type = candidate.asSubclass(targetType);
            try {
                T instance = Objects.requireNonNull(factory.apply(type), "Factory returned null");
                if (!type.isInstance(instance)) throw new IllegalArgumentException("Factory returned the wrong type");
                instances.add(instance);
            } catch (RuntimeException e) {
                throw new IllegalStateException("Could not create AutoReg candidate " + candidate.getName(), e);
            }
        }
        return List.copyOf(instances);
    }

    public static boolean isNoArgConstructable(Class<?> type) {
        if (type.isInterface() || Modifier.isAbstract(type.getModifiers()) || type.isAnnotation()) return false;
        try {
            return type.getDeclaredConstructor().trySetAccessible();
        } catch (NoSuchMethodException | SecurityException e) {
            return false;
        }
    }

    public static <T> T tryNoArgConstruct(Class<? extends T> type) {
        try {
            var constructor = type.getDeclaredConstructor();
            if (!constructor.trySetAccessible()) throw new IllegalAccessException("Constructor is inaccessible");
            return constructor.newInstance();
        } catch (InvocationTargetException e) {
            throw new IllegalStateException("Constructor failed for " + type.getName(), e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalArgumentException("Provide an accessible no-argument constructor or a factory for " + type.getName(), e);
        }
    }

    private static void validatePackage(String name) {
        if (name == null || !name.matches("[A-Za-z_$][A-Za-z0-9_$]*(\\.[A-Za-z_$][A-Za-z0-9_$]*)*")) {
            throw new IllegalArgumentException("Invalid package name: " + name);
        }
    }
}
