package example.plugin;

import io.github.witch.litelib.config.ConfigFile;
import io.github.witch.litelib.config.ConfigManager;
import org.bukkit.plugin.java.JavaPlugin;

public final class ConfigurationExample {
    private final ConfigManager configs;
    private final ConfigFile settings;

    public ConfigurationExample(JavaPlugin plugin) {
        configs = new ConfigManager(plugin);
        settings = configs.load("config.yml", yaml -> {
            if (!yaml.isInt("limits.maximum") || yaml.getInt("limits.maximum") < 1) {
                throw new IllegalArgumentException("limits.maximum must be a positive integer");
            }
        });
    }

    public int maximum() {
        return settings.snapshot().getInt("limits.maximum");
    }

    public void setMaximum(int value) {
        settings.save(yaml -> yaml.set("limits.maximum", value));
    }

    public void reload() {
        configs.reloadAll();
    }
}
