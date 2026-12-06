package io.github.witch.litelib.autoreg;

import io.github.witch.litelib.autoreg.fixtures.Marker;
import io.github.witch.litelib.autoreg.fixtures.Task;
import io.github.witch.litelib.autoreg.fixtures.good.Candidates;
import io.github.witch.litelib.autoreg.fixtures.injected.Injected;
import io.github.witch.litelib.autoreg.impl.PluginClassScanner;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class AutoRegistrarTest {
    private static final String FIXTURES = "io.github.witch.litelib.autoreg.fixtures";

    @Test
    void scansWithoutInitializingClasses() {
        var classes = new PluginClassScanner(getClass()).scan(getClass().getClassLoader(), List.of(FIXTURES + ".lazy"));
        assertEquals(1, classes.size());
        assertNull(System.getProperty("litelib.test.class-initialized"));
    }

    @Test
    void filtersCandidatesAndReleasesThemInReverseOrderOnce() {
        var events = new ArrayList<String>();
        var registration = registrar("good", "good").registerToHandler(handler(events, false, false));
        assertEquals(2, registration.instances().size());
        assertEquals(List.of("+First", "+Second"), events);
        registration.close();
        registration.close();
        assertEquals(List.of("+First", "+Second", "-Second", "-First"), events);
    }

    @Test
    void rollsBackTheFailingTargetAndEarlierTargets() {
        var events = new ArrayList<String>();
        assertThrows(IllegalStateException.class, () -> registrar("good").registerToHandler(handler(events, true, false)));
        assertEquals(List.of("+First", "+Second", "-Second", "-First"), events);
    }

    @Test
    void cleanupAttemptsEveryTargetEvenWhenOneFails() {
        var events = new ArrayList<String>();
        var registration = registrar("good").registerToHandler(handler(events, false, true));
        var error = assertThrows(IllegalStateException.class, registration::close);
        assertEquals(1, error.getSuppressed().length);
        assertEquals(List.of("+First", "+Second", "-Second", "-First"), events);
        assertDoesNotThrow(registration::close);
    }

    @Test
    void supportsConstructorInjectionThroughTheFactory() {
        var events = new ArrayList<String>();
        try (var registration = registrar("injected").registerToHandler(
                handler(events, false, false), type -> new Injected("shared"))) {
            assertEquals("shared", ((Injected) registration.instances().getFirst()).dependency);
        }
    }

    @Test
    void constructionFailurePrecedesAllRegistration() {
        var events = new ArrayList<String>();
        var error = assertThrows(IllegalStateException.class, () -> registrar("good", "injected")
                .registerToHandler(handler(events, false, false)));
        assertTrue(error.getMessage().contains("Injected"));
        assertTrue(events.isEmpty());
    }

    @Test
    void respectsCustomHandlerFiltering() {
        var events = new ArrayList<String>();
        var handler = new AbstractRegisterHandler<Task>(Task.class) {
            public void register(Task target) { events.add(target.getClass().getSimpleName()); }
            public boolean canHandle(Class<?> type) { return type == Candidates.First.class; }
        };
        try (var registration = registrar("good").registerToHandler(handler)) {
            assertEquals(List.of("First"), events);
            assertEquals(1, registration.instances().size());
        }
    }

    @Test
    void supportsInjectedScannersAndComposedMutableConfiguration() {
        var registrar = AutoRegistrar.create(getClass()).addPackages("example.commands")
                .setScanner((loader, packages) -> {
                    assertEquals(List.of("example.filtered"), packages);
                    return Set.of(Candidates.Second.class, Candidates.First.class);
                })
                .modifyPackages(packages -> { packages.clear(); packages.add("example.filtered"); })
                .filter(type -> false)
                .modifyFilters(filters -> { filters.clear(); filters.add(type -> type == Candidates.Second.class); });
        var instances = registrar.discover(Task.class);
        assertEquals(1, instances.size());
        assertInstanceOf(Candidates.Second.class, instances.getFirst());
    }

    @Test
    void classloaderFactoryUsesTheGuavaAdapter() {
        var instances = AutoRegistrar.create(getClass().getClassLoader()).addPackages(FIXTURES + ".injected")
                .discover(Task.class, type -> new Injected("guava"));
        assertEquals(1, instances.size());
        assertEquals("guava", ((Injected) instances.getFirst()).dependency);
    }

    @Test
    void constructorCheckAndConstructionUseTheSameAccessRules() {
        assertTrue(AutoRegistrar.isNoArgConstructable(PrivateConstructor.class));
        assertNotNull(AutoRegistrar.tryNoArgConstruct(PrivateConstructor.class));
        assertFalse(AutoRegistrar.isNoArgConstructable(Task.class));
        assertFalse(AutoRegistrar.isNoArgConstructable(Injected.class));
    }

    @Test
    void scansOnlyTheAnchorsJarWithoutDirectoryEntries(@TempDir Path directory) throws Exception {
        String name = Candidates.First.class.getName();
        String resource = name.replace('.', '/') + ".class";
        Path path = directory.resolve("plugin.jar");
        try (var output = new JarOutputStream(Files.newOutputStream(path));
             var input = getClass().getClassLoader().getResourceAsStream(resource)) {
            output.putNextEntry(new JarEntry(resource));
            assertNotNull(input);
            input.transferTo(output);
            output.closeEntry();
        }
        try (var loader = new URLClassLoader(new URL[] {path.toUri().toURL()}, getClass().getClassLoader()) {
            @Override
            protected Class<?> loadClass(String requested, boolean resolve) throws ClassNotFoundException {
                if (requested.equals(name)) {
                    synchronized (getClassLoadingLock(requested)) {
                        Class<?> type = findLoadedClass(requested);
                        if (type == null) type = findClass(requested);
                        if (resolve) resolveClass(type);
                        return type;
                    }
                }
                return super.loadClass(requested, resolve);
            }
        }) {
            Class<?> anchor = Class.forName(name, false, loader);
            var classes = new PluginClassScanner(anchor).scan(loader, List.of(FIXTURES + ".good"));
            assertEquals(Set.of(anchor), classes);
        }
        assertDoesNotThrow(() -> Files.delete(path));
    }

    @Test
    void noPackagesDoesNotScanAndInvalidPackagesFailEarly() {
        var registrar = AutoRegistrar.create(getClass()).setScanner((loader, packages) -> { throw new AssertionError("Should not scan"); });
        assertTrue(registrar.discover(Task.class).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> registrar.addPackages(""));
        assertThrows(IllegalArgumentException.class, () -> registrar.addPackages("../escape"));
    }

    private AutoRegistrar registrar(String... suffixes) {
        return AutoRegistrar.create(getClass()).addPackages(java.util.Arrays.stream(suffixes)
                .map(suffix -> FIXTURES + '.' + suffix).toArray(String[]::new))
                .filter(type -> type.isAnnotationPresent(Marker.class));
    }

    private static AbstractRegisterHandler<Task> handler(List<String> events, boolean failRegister, boolean failCleanup) {
        return new AbstractRegisterHandler<>(Task.class) {
            public void register(Task target) {
                events.add("+" + target.getClass().getSimpleName());
                if (failRegister && target instanceof Candidates.Second) throw new IllegalStateException("register failed");
            }
            public void unregister(Task target) {
                events.add("-" + target.getClass().getSimpleName());
                if (failCleanup && target instanceof Candidates.Second) throw new IllegalStateException("cleanup failed");
            }
        };
    }

    private static final class PrivateConstructor {
        private PrivateConstructor() { }
    }
}
