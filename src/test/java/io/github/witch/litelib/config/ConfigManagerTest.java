package io.github.witch.litelib.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ConfigManagerTest {
    @TempDir
    Path directory;

    @Test
    void releasesUtf8DefaultsToNestedPathsWithoutChangingTheirContents() throws IOException {
        String defaults = "# 中文说明\r\nmessage: '你好'\r\n";
        var requested = new java.util.ArrayList<String>();
        var configs = new ConfigManager(directory, name -> {
            requested.add(name);
            return bytes(defaults);
        });
        var file = configs.load("lang\\messages.yaml");
        assertEquals("lang/messages.yaml", file.name());
        assertEquals(List.of("lang/messages.yaml"), requested);
        assertEquals(defaults, Files.readString(file.path()));
        assertEquals("你好", file.snapshot().getString("message"));
        assertSame(file, configs.get("lang/messages.yaml"));
        assertSame(file, configs.get("lang\\messages.yaml"));
        assertEquals(List.of("lang/messages.yaml"), configs.names());
        assertThrows(UnsupportedOperationException.class, () -> configs.names().clear());
    }

    @Test
    void existingFilesTakePrecedenceAndDoNotOpenBundledResources() throws IOException {
        Files.writeString(directory.resolve("config.yml"), "count: 9\n");
        var configs = new ConfigManager(directory, name -> { throw new AssertionError("Existing file must be used"); });
        assertEquals(9, configs.load("config.yml").snapshot().getInt("count"));
    }

    @Test
    void missingResourceIsAnErrorAndCreateExplicitlyPermitsEmptyDocuments() throws IOException {
        var configs = manager(Map.of());
        var error = assertThrows(ConfigException.class, () -> configs.load("missing.yml"));
        assertInstanceOf(NoSuchFileException.class, error.getCause());
        assertEquals(directory.resolve("missing.yml"), error.path());
        assertFalse(configs.isLoaded("missing.yml"));
        assertFalse(Files.exists(error.path()));
        var empty = configs.create("data/player.yml");
        assertTrue(empty.snapshot().getKeys(false).isEmpty());
        assertEquals("", Files.readString(empty.path()));
    }

    @Test
    void createStillUsesBundledDefaultsWhenAvailable() {
        var configs = manager(Map.of("data.yml", "count: 7\n"));
        assertEquals(7, configs.create("data.yml").snapshot().getInt("count"));
    }

    @Test
    void separateManagersDoNotShareConfigurationState() {
        var first = new ConfigManager(directory.resolve("one"), name -> bytes("count: 1\n"));
        var second = new ConfigManager(directory.resolve("two"), name -> bytes("count: 2\n"));
        var a = first.load("config.yml");
        var b = second.load("config.yml");
        a.save(yaml -> yaml.set("count", 8));
        assertEquals(8, a.snapshot().getInt("count"));
        assertEquals(2, b.snapshot().getInt("count"));
        assertNotEquals(a.path(), b.path());
    }

    @Test
    void closesResourceStreamsEvenWhenTheDefaultsAreInvalid() {
        var closed = new AtomicInteger();
        var configs = new ConfigManager(directory, name -> new ByteArrayInputStream("count: [".getBytes(StandardCharsets.UTF_8)) {
            @Override
            public void close() throws IOException {
                closed.incrementAndGet();
                super.close();
            }
        });
        assertThrows(ConfigException.class, () -> configs.load("invalid.yml"));
        assertEquals(1, closed.get());
        assertFalse(configs.isLoaded("invalid.yml"));
        assertFalse(Files.exists(directory.resolve("invalid.yml")));
    }

    @Test
    void invalidUtf8AndResourceIoErrorsKeepTheirCauseAndPath() {
        var invalidUtf8 = new ConfigManager(directory, name -> new ByteArrayInputStream(new byte[] {(byte) 0xc3, 0x28}));
        var decoding = assertThrows(ConfigException.class, () -> invalidUtf8.load("bad.yml"));
        assertInstanceOf(java.nio.charset.CharacterCodingException.class, decoding.getCause());
        var original = new IOException("resource unavailable");
        var unavailable = new ConfigManager(directory, name -> { throw original; });
        var error = assertThrows(ConfigException.class, () -> unavailable.load("other.yml"));
        assertSame(original, error.getCause());
        assertEquals(directory.resolve("other.yml"), error.path());
    }

    @ParameterizedTest
    @ValueSource(strings = {"count: [", "- a\n- b", "count: 1\ncount: 2", "outer:\n  a: 1\n  a: 2",
            "object: !!java.net.URL [https://example.org/]"})
    void rejectsMalformedAndDuplicateYamlWithoutPublishingIt(String contents) throws IOException {
        Files.writeString(directory.resolve("bad.yml"), contents);
        var configs = manager(Map.of());
        var error = assertThrows(ConfigException.class, () -> configs.load("bad.yml"));
        assertEquals(directory.resolve("bad.yml"), error.path());
        assertFalse(configs.isLoaded("bad.yml"));
        assertEquals(contents, Files.readString(error.path()));
    }

    @Test
    void validatesBeforeReleasingDefaultsAndDoesNotLeakTheValidationObject() {
        var configs = manager(Map.of("rejected.yml", "count: -1\n", "valid.yml", "count: 3\n"));
        assertThrows(ConfigException.class, () -> configs.load("rejected.yml", ConfigManagerTest::positiveCount));
        assertFalse(Files.exists(directory.resolve("rejected.yml")));
        var seen = new java.util.concurrent.atomic.AtomicReference<org.bukkit.configuration.file.YamlConfiguration>();
        var file = configs.load("valid.yml", seen::set);
        seen.get().set("count", 99);
        assertEquals(3, file.snapshot().getInt("count"));
    }

    @Test
    void doesNotOverwriteAFileCreatedWhileDefaultsAreBeingRead() throws IOException {
        var configs = new ConfigManager(directory, name -> {
            Files.writeString(directory.resolve(name), "count: 11\n");
            return bytes("count: 3\n");
        });
        var file = configs.load("raced.yml");
        assertEquals(11, file.snapshot().getInt("count"));
        assertEquals("count: 11\n", Files.readString(file.path()));
        assertNoTemporaryFiles();
    }

    @Test
    void rejectsDuplicateRegistrationInsteadOfSilentlyIgnoringANewValidator() {
        var configs = manager(Map.of("config.yml", "count: 1\n"));
        var file = configs.load("config.yml");
        var error = assertThrows(ConfigException.class, () -> configs.load("config.yml", yaml -> { throw new AssertionError(); }));
        assertInstanceOf(IllegalStateException.class, error.getCause());
        assertSame(file, configs.get("config.yml"));
        assertThrows(IllegalStateException.class, () -> configs.get("unloaded.yml"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "config.json", "../outside.yml", "sub/../config.yml", "/absolute.yml",
            "C:\\outside.yml", "sub//config.yml", "./config.yml", "config.yml ", "\\\\server\\share\\config.yml"})
    void rejectsInvalidOrEscapingNamesBeforeTouchingResources(String name) {
        var configs = new ConfigManager(directory, requested -> { throw new AssertionError("Invalid path reached resources"); });
        assertThrows(IllegalArgumentException.class, () -> configs.load(name));
        assertTrue(configs.names().isEmpty());
    }

    @Test
    void rejectsAnAliasOfAnAlreadyRegisteredPhysicalFile() throws IOException {
        var configs = manager(Map.of("config.yml", "count: 1\n"));
        var file = configs.load("config.yml");
        Path alias = directory.resolve("alias.yml");
        Files.createLink(alias, file.path());
        assertThrows(ConfigException.class, () -> configs.load("alias.yml"));
        assertEquals(List.of("config.yml"), configs.names());
    }

    @Test
    void anUnrelatedDeletedFileDoesNotPreventLoadingAnotherConfiguration() throws IOException {
        var configs = manager(Map.of("first.yml", "count: 1\n", "second.yml", "count: 2\n"));
        var first = configs.load("first.yml");
        Files.delete(first.path());
        Files.writeString(directory.resolve("second.yml"), "count: 7\n");
        assertEquals(7, configs.load("second.yml").snapshot().getInt("count"));
        assertEquals(1, first.snapshot().getInt("count"));
    }

    @Test
    void longValidFilenamesDoNotOverflowTheTemporaryFilenameLimit() throws IOException {
        var configs = manager(Map.of());
        String name = longestSupportedFilename();
        var file = configs.create(name);
        file.save(yaml -> yaml.set("count", 2));
        file.reload();
        assertEquals(2, file.snapshot().getInt("count"));
    }

    private String longestSupportedFilename() throws IOException {
        // Encrypted build filesystems may allow fewer bytes than ext4 or NTFS.
        // Probe the destination name separately so this still tests temporary-file overflow.
        for (int length = 240; length >= 16; length -= 16) {
            String name = "c".repeat(length) + ".yml";
            Path probe = directory.resolve(name);
            try {
                Files.createFile(probe);
            } catch (java.nio.file.FileSystemException error) {
                if (length == 16) throw error;
                continue;
            }
            Files.delete(probe);
            return name;
        }
        throw new AssertionError("No supported configuration filename");
    }

    @Test
    void rejectsNestedSymbolicLinksWhenTheFileSystemAllowsCreatingThem() throws IOException {
        var configs = new ConfigManager(directory.resolve("managed"), name -> bytes("count: 1\n"));
        Path outside = Files.createDirectory(directory.resolve("outside"));
        try {
            Files.createSymbolicLink(directory.resolve("managed/redirect"), outside);
        } catch (UnsupportedOperationException | IOException e) {
            assumeTrue(false, "Creating symlinks requires filesystem support and OS privileges: " + e.getMessage());
        }
        assertThrows(ConfigException.class, () -> configs.load("redirect/config.yml"));
        assertFalse(Files.exists(outside.resolve("config.yml")));
    }

    private ConfigManager manager(Map<String, String> defaults) {
        return new ConfigManager(directory, name -> defaults.containsKey(name) ? bytes(defaults.get(name)) : null);
    }

    private static ByteArrayInputStream bytes(String contents) {
        return new ByteArrayInputStream(contents.getBytes(StandardCharsets.UTF_8));
    }

    static void positiveCount(org.bukkit.configuration.file.YamlConfiguration yaml) {
        if (!yaml.isInt("count") || yaml.getInt("count") < 1) throw new IllegalArgumentException("count must be a positive integer");
    }

    private void assertNoTemporaryFiles() throws IOException {
        try (var paths = Files.walk(directory)) {
            assertTrue(paths.noneMatch(path -> path.getFileName().toString().endsWith(".tmp")));
        }
    }
}
