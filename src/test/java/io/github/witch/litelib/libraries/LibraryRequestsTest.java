package io.github.witch.litelib.libraries;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.ToolProvider;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class LibraryRequestsTest {
    @TempDir
    Path directory;

    @Test
    void readsConsumerYamlAndSkipsItsOwnJar() throws IOException {
        Path own = jar("LiteLib.jar", Map.of(LibraryRequests.YAML_RESOURCE,
                "libraries: [example:self-should-be-skipped:9.0]".getBytes(StandardCharsets.UTF_8)));
        jar("Consumer.jar", Map.of(LibraryRequests.YAML_RESOURCE,
                "libraries: [example:consumer:2.0]".getBytes(StandardCharsets.UTF_8)));
        jar("Unrelated.jar", Map.of("unrelated.txt", new byte[0]));
        Files.writeString(directory.resolve("Disabled.jar.disabled"), "not a jar");
        var plan = LibraryRequests.collect(directory, own, LibraryPlan.builder().library("example:default:1.0").build());
        assertEquals(java.util.List.of("example:default:1.0", "example:consumer:2.0"), plan.libraries());
    }

    @Test
    void discoversJavaDeclarationInANonInitializedConsumerJar() throws Exception {
        Path own = jar("LiteLib.jar", Map.of());
        Path sources = Files.createDirectory(directory.resolve("sources"));
        Path source = sources.resolve("ConsumerLibraries.java");
        Files.writeString(source, """
                package fixture;
                import io.github.witch.litelib.libraries.LibraryDeclaration;
                import io.github.witch.litelib.libraries.LibraryPlan;
                public final class ConsumerLibraries implements LibraryDeclaration {
                    public void declare(LibraryPlan.Builder libraries) {
                        libraries.library("example:programmatic:3.0");
                    }
                }
                """);
        String classpath = Path.of(LibraryDeclaration.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null,
                "-classpath", classpath, "-d", sources.toString(), source.toString()));
        Path consumer = jar("Consumer.jar", Map.of(
                "fixture/ConsumerLibraries.class", Files.readAllBytes(sources.resolve("fixture/ConsumerLibraries.class")),
                "META-INF/services/" + LibraryDeclaration.class.getName(), "fixture.ConsumerLibraries\n".getBytes(StandardCharsets.UTF_8),
                LibraryRequests.YAML_RESOURCE, "libraries: [example:file:1.0]".getBytes(StandardCharsets.UTF_8)));
        var plan = LibraryRequests.collect(directory, own, LibraryPlan.builder().build());
        assertTrue(plan.libraries().contains("example:programmatic:3.0"));
        assertTrue(plan.libraries().contains("example:file:1.0"));
        assertDoesNotThrow(() -> Files.delete(consumer));
    }

    @Test
    void reportsTheConsumerJarOnVersionConflict() throws IOException {
        Path own = jar("LiteLib.jar", Map.of());
        jar("Consumer.jar", Map.of(LibraryRequests.YAML_RESOURCE,
                "libraries: [example:client:2.0]".getBytes(StandardCharsets.UTF_8)));
        var error = assertThrows(IllegalStateException.class, () -> LibraryRequests.collect(directory, own,
                LibraryPlan.builder().library("example:client:1.0").build()));
        assertTrue(error.getMessage().contains("Consumer.jar"));
        assertTrue(error.getMessage().contains("Conflicting"));
    }

    @Test
    void includesPaperCommandLineJarsAndDirectoriesOutsideThePluginDirectory() throws IOException {
        Path own = jar("LiteLib.jar", Map.of());
        Path external = Files.createDirectory(directory.resolve("external plugins"));
        Path first = jar("First.jar", Map.of(LibraryRequests.YAML_RESOURCE,
                "libraries: [example:first:1.0]".getBytes(StandardCharsets.UTF_8)));
        Files.move(first, external.resolve("First.jar"));
        Path second = jar("Second.jar", Map.of(LibraryRequests.YAML_RESOURCE,
                "libraries: [example:second:2.0]".getBytes(StandardCharsets.UTF_8)));
        Files.move(second, external.resolve("Second.jar"));
        var plan = LibraryRequests.collect(directory, own, LibraryPlan.builder().build(), java.util.List.of(
                "-Dunrelated=true", "--add-plugin=" + external.resolve("First.jar"),
                "--add-extra-plugin-jar", external.resolve("First.jar").toString(),
                "--add-plugin-dir", external.toString(), "--add-extra-plugin-dir=" + external));
        assertEquals(java.util.List.of("example:first:1.0", "example:second:2.0"), plan.libraries());
    }

    @Test
    void explicitSourcesWorkWhenTheJdkCannotExposeProcessArguments() throws IOException {
        Path own = jar("LiteLib.jar", Map.of());
        Path externalDirectory = Files.createDirectory(directory.resolve("outside"));
        Path request = jar("External.jar", Map.of(LibraryRequests.YAML_RESOURCE,
                "libraries: [example:explicit:1.0]".getBytes(StandardCharsets.UTF_8)));
        Path external = Files.move(request, externalDirectory.resolve("External.jar"));
        var plan = LibraryRequests.collect(directory, own, LibraryPlan.builder().build(), java.util.List.of(),
                java.util.List.of(external, externalDirectory));
        assertEquals(java.util.List.of("example:explicit:1.0"), plan.libraries());
    }

    private Path jar(String name, Map<String, byte[]> entries) throws IOException {
        Path path = directory.resolve(name);
        try (var output = new JarOutputStream(Files.newOutputStream(path))) {
            for (var entry : entries.entrySet()) {
                output.putNextEntry(new JarEntry(entry.getKey()));
                output.write(entry.getValue());
                output.closeEntry();
            }
        }
        return path;
    }
}
