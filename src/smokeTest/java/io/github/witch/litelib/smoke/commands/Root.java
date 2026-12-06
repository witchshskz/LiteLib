package io.github.witch.litelib.smoke.commands;

import io.github.witch.litelib.command.BaseCommand;
import io.github.witch.litelib.command.AbstractMainCommand;
import io.github.witch.litelib.command.CommandInfo;
import io.github.witch.litelib.autoreg.AutoRegistrar;
import io.github.witch.litelib.smoke.SmokePlugin;

@CommandInfo(name = "llprobe", aliases = "llp", permission = "smoke.use", description = "Smoke command tree")
public final class Root extends AbstractMainCommand<SmokePlugin> {
    public Root(SmokePlugin plugin) {
        super(plugin);
    }

    @Override
    protected void configureDiscovery(AutoRegistrar registrar) {
        registrar.filter(type -> type != Excluded.class);
    }

    @Override
    protected BaseCommand createCommand(Class<? extends BaseCommand> type) {
        if (type == Echo.class) return new Echo(plugin()::recordEcho);
        return super.createCommand(type);
    }
}
