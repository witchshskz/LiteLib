package io.github.witch.litelib.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class ConfigTransactionsTest {
    @TempDir
    Path directory;

    @ParameterizedTest
    @ValueSource(strings = {"count: [", "count: -1\n"})
    void reloadAllKeepsEveryPreviousDocumentWhenAnyCandidateFails(String invalid) throws Exception {
        var configs = manager();
        var first = configs.load("first.yml", ConfigManagerTest::positiveCount);
        var second = configs.load("second.yml", ConfigManagerTest::positiveCount);
        Files.writeString(first.path(), "count: 10\n");
        Files.writeString(second.path(), invalid);
        var error = assertThrows(ConfigException.class, configs::reloadAll);
        assertEquals(second.path(), error.path());
        assertEquals(1, first.snapshot().getInt("count"));
        assertEquals(1, second.snapshot().getInt("count"));
        assertEquals("count: 10\n", Files.readString(first.path()));
        assertEquals(invalid, Files.readString(second.path()));
        Files.writeString(second.path(), "count: 20\n");
        configs.reloadAll();
        assertSame(first, configs.get("first.yml"));
        assertSame(second, configs.get("second.yml"));
        assertEquals(10, first.snapshot().getInt("count"));
        assertEquals(20, second.snapshot().getInt("count"));
    }

    @Test
    void concurrentEditsAreSerializedWithoutLosingUpdates() throws Exception {
        var file = manager().load("counter.yml");
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Void> increment = () -> {
                assertTrue(start.await(5, TimeUnit.SECONDS));
                for (int i = 0; i < 10; i++) file.save(yaml -> yaml.set("count", yaml.getInt("count") + 1));
                return null;
            };
            var first = executor.submit(increment);
            var second = executor.submit(increment);
            start.countDown();
            first.get(20, TimeUnit.SECONDS);
            second.get(20, TimeUnit.SECONDS);
        }
        assertEquals(21, file.snapshot().getInt("count"));
        file.reload();
        assertEquals(21, file.snapshot().getInt("count"));
    }

    @Test
    void validatorsCannotReenterMutationOrPartiallyRegisterAnotherFile() {
        var configs = manager();
        var file = configs.load("config.yml", yaml -> {
            ConfigManagerTest.positiveCount(yaml);
            if (yaml.getInt("count") == 9) configs.create("nested.yml");
        });
        assertThrows(ConfigException.class, () -> file.save(yaml -> yaml.set("count", 9)));
        assertFalse(configs.isLoaded("nested.yml"));
        assertFalse(Files.exists(directory.resolve("nested.yml")));
        assertEquals(1, file.snapshot().getInt("count"));
        file.save(yaml -> yaml.set("count", 2));
        assertEquals(2, file.snapshot().getInt("count"));
    }

    private ConfigManager manager() {
        return new ConfigManager(directory, name -> new ByteArrayInputStream("count: 1\n".getBytes(StandardCharsets.UTF_8)));
    }
}
