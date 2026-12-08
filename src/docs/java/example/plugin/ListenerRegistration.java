package example.plugin;

import io.github.witch.litelib.autoreg.AbstractRegisterHandler;
import io.github.witch.litelib.autoreg.AutoRegistrar;
import io.github.witch.litelib.autoreg.Registration;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

public final class ListenerRegistration {
    private ListenerRegistration() {}

    public static Registration<Listener> register(JavaPlugin plugin) {
        return AutoRegistrar.create(plugin.getClass())
                .addPackages("example.plugin.listeners")
                .registerToHandler(new AbstractRegisterHandler<Listener>(Listener.class) {
                    @Override
                    public void register(Listener listener) {
                        plugin.getServer().getPluginManager().registerEvents(listener, plugin);
                    }

                    @Override
                    public void unregister(Listener listener) {
                        HandlerList.unregisterAll(listener);
                    }
                });
    }
}
