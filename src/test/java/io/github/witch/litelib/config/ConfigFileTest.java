package io.github.witch.litelib.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class ConfigFileTest {
    @TempDir
    Path directory;

    @Test
    void snapshotsAreDetachedIncludingNestedSectionsAndCollections() {
        var file = manager("nested:\n  enabled: true\nvalues: [one, two]\n").load("config.yml");
        var snapshot = file.snapshot();
        snapshot.getConfigurationSection("nested").set("enabled", false);
        snapshot.set("values", List.of("changed"));
        assertTrue(file.snapshot().getBoolean("nested.enabled"));
        assertEquals(List.of("one", "two"), file.snapshot().getStringList("values"));
    }

    @Test
    void savePublishesOnlyTheSerializedCandidateAndAllowsCallbackReads() throws IOException {
        var configs = manager("count: 1\n");
        var file = configs.load("config.yml", ConfigManagerTest::positiveCount);
        var leaked = new AtomicReference<YamlConfiguration>();
        file.save(yaml -> {
            assertSame(file, configs.get("config.yml"));
            assertEquals(1, file.snapshot().getInt("count"));
            yaml.set("count", 2);
            leaked.set(yaml);
        });
        leaked.get().set("count", 99);
        assertEquals(2, file.snapshot().getInt("count"));
        assertTrue(Files.readString(file.path()).contains("count: 2"));
    }

    @Test
    void callerOwnedDocumentsAreExplicitlySavedToTheBoundFile() {
        var configs = manager("count: 1\n");
        var first = configs.load("first.yml");
        var second = configs.load("second.yml");
        var document = first.snapshot();
        document.set("count", 7);
        second.save(document);
        document.set("count", 9);
        assertEquals(1, first.snapshot().getInt("count"));
        assertEquals(7, second.snapshot().getInt("count"));
    }

    @Test
    void preservesHeaderBlockAndInlineCommentsAcrossSaveAndReload() throws IOException {
        var file = manager("# file header\n\n# desired size\ncount: 3 # inline note\n").load("config.yml");
        file.save(yaml -> yaml.set("count", 4));
        String saved = Files.readString(file.path());
        assertTrue(saved.contains("# file header"));
        assertTrue(saved.contains("# desired size"));
        assertTrue(saved.contains("# inline note"));
        file.reload();
        assertEquals(4, file.snapshot().getInt("count"));
        assertTrue(file.snapshot().getInlineComments("count").contains("inline note"));
    }

    @Test
    void roundTripsBukkitSerializableValues() {
        var file = manager("count: 1\n").load("config.yml");
        file.save(yaml -> yaml.set("offset", new Vector(1.5, 2.0, -4.0)));
        file.reload();
        assertEquals(new Vector(1.5, 2.0, -4.0), file.snapshot().getVector("offset"));
    }

    @Test
    void failedEditorsAndValidatorsLeaveDiskAndMemoryUntouched() throws IOException {
        var file = manager("count: 3\n").load("config.yml", ConfigManagerTest::positiveCount);
        String original = Files.readString(file.path());
        assertThrows(ConfigException.class, () -> file.save(yaml -> {
            yaml.set("count", 7);
            throw new IllegalArgumentException("edit failed");
        }));
        var rejected = assertThrows(ConfigException.class, () -> file.save(yaml -> yaml.set("count", -1)));
        assertEquals(file.path(), rejected.path());
        assertInstanceOf(IllegalArgumentException.class, rejected.getCause());
        assertEquals(original, Files.readString(file.path()));
        assertEquals(3, file.snapshot().getInt("count"));
        assertNoTemporaryFiles();
    }

    @Test
    void failedReloadDoesNotReplaceTheLastValidSnapshotOrOverwriteTheBrokenFile() throws IOException {
        var file = manager("count: 3\n").load("config.yml", ConfigManagerTest::positiveCount);
        Files.writeString(file.path(), "count: [");
        assertThrows(ConfigException.class, file::reload);
        assertEquals(3, file.snapshot().getInt("count"));
        assertThrows(ConfigException.class, () -> file.save(yaml -> yaml.set("count", 4)));
        assertEquals("count: [", Files.readString(file.path()));
        Files.writeString(file.path(), "count: 6\n");
        file.reload();
        assertEquals(6, file.snapshot().getInt("count"));
    }

    @Test
    void externalEditsRequireReloadBeforeSaving() throws IOException {
        var file = manager("count: 3\n").load("config.yml");
        Files.writeString(file.path(), "count: 8\n");
        var error = assertThrows(ConfigException.class, () -> file.save(yaml -> yaml.set("count", 4)));
        assertInstanceOf(ConcurrentModificationException.class, error.getCause());
        assertEquals(3, file.snapshot().getInt("count"));
        assertEquals("count: 8\n", Files.readString(file.path()));
        file.reload();
        file.save(yaml -> yaml.set("count", 9));
        assertEquals(9, file.snapshot().getInt("count"));
        assertNoTemporaryFiles();
    }

    @Test
    void managersForTheSameDirectoryDetectStaleSaves() {
        var first = manager("count: 1\n").load("config.yml");
        var second = manager("count: 1\n").load("config.yml");
        first.save(yaml -> yaml.set("count", 2));
        assertThrows(ConfigException.class, () -> second.save(yaml -> yaml.set("count", 3)));
        second.reload();
        second.save(yaml -> yaml.set("count", 3));
        first.reload();
        assertEquals(3, first.snapshot().getInt("count"));
    }

    @Test
    void deletedFilesAreNotSilentlyRecreatedDuringReloadOrSave() throws IOException {
        var file = manager("count: 3\n").load("config.yml");
        Files.delete(file.path());
        assertThrows(ConfigException.class, file::reload);
        assertThrows(ConfigException.class, () -> file.save(yaml -> yaml.set("count", 4)));
        assertEquals(3, file.snapshot().getInt("count"));
        assertFalse(Files.exists(file.path()));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void failedReplacementOfAReadOnlyFileCleansTheStagedFileAndKeepsTheOldState() throws IOException {
        var file = manager("count: 3\n").load("config.yml");
        var attributes = Files.getFileAttributeView(file.path(), java.nio.file.attribute.DosFileAttributeView.class);
        attributes.setReadOnly(true);
        try {
            assertThrows(ConfigException.class, () -> file.save(yaml -> yaml.set("count", 4)));
            assertEquals("count: 3\n", Files.readString(file.path()));
            assertEquals(3, file.snapshot().getInt("count"));
            assertNoTemporaryFiles();
        } finally {
            attributes.setReadOnly(false);
        }
        file.save(yaml -> yaml.set("count", 4));
        assertEquals(4, file.snapshot().getInt("count"));
    }

    @Test
    void nestedMutationsAreRejectedAndTheManagerCanBeUsedAfterwards() throws IOException {
        var configs = manager("count: 1\n");
        var file = configs.load("config.yml");
        assertThrows(ConfigException.class, () -> file.save(yaml -> {
            yaml.set("count", 9);
            file.save(nested -> nested.set("count", 8));
        }));
        assertThrows(ConfigException.class, () -> file.save(yaml -> configs.create("nested.yml")));
        assertEquals(List.of("config.yml"), configs.names());
        assertEquals("count: 1\n", Files.readString(file.path()));
        file.save(yaml -> yaml.set("count", 2));
        assertEquals(2, file.snapshot().getInt("count"));
    }

    private ConfigManager manager(String defaults) {
        return new ConfigManager(directory, name -> new ByteArrayInputStream(defaults.getBytes(StandardCharsets.UTF_8)));
    }

    private void assertNoTemporaryFiles() throws IOException {
        try (var paths = Files.walk(directory)) {
            assertTrue(paths.noneMatch(path -> path.getFileName().toString().endsWith(".tmp")));
        }
    }
}
