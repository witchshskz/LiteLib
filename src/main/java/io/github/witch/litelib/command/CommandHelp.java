package io.github.witch.litelib.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;

import java.util.ArrayList;
import java.util.List;

final class CommandHelp {
    private static final int PAGE_SIZE = 8;

    private CommandHelp() {
    }

    static void send(CommandTree.Node node, CommandSender sender, int requestedPage) {
        var lines = new ArrayList<Component>();
        append(node.children, sender, "", lines);
        int pages = Math.max(1, (lines.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int page = Math.max(1, Math.min(requestedPage, pages));
        sender.sendMessage(Component.text('/' + node.path() + " — " + page + '/' + pages, NamedTextColor.GOLD));
        if (lines.isEmpty()) {
            sender.sendMessage(Component.text("No available subcommands.", NamedTextColor.GRAY));
        }
        lines.stream().skip((long) (page - 1) * PAGE_SIZE).limit(PAGE_SIZE).forEach(sender::sendMessage);
        if (page < pages) {
            String next = '/' + node.path() + " help " + (page + 1);
            sender.sendMessage(Component.text("Next: " + next, NamedTextColor.YELLOW)
                    .clickEvent(ClickEvent.runCommand(next)));
        }
    }

    private static void append(List<CommandTree.Node> nodes, CommandSender sender, String prefix, List<Component> lines) {
        var visible = nodes.stream().filter(node -> node.canUse(sender)).toList();
        for (int i = 0; i < visible.size(); i++) {
            var node = visible.get(i);
            boolean last = i == visible.size() - 1;
            String path = '/' + node.path();
            String usage = node.info.usage().length == 0 ? "" : " " + node.info.usage()[0];
            var line = Component.text(prefix + (last ? "└─ " : "├─ "), NamedTextColor.DARK_GRAY)
                    .append(Component.text(path + usage, NamedTextColor.AQUA)
                            .clickEvent(ClickEvent.suggestCommand(path + ' ')))
                    .append(Component.text(" — " + node.info.description(), NamedTextColor.GRAY));
            lines.add(line);
            append(node.children, sender, prefix + (last ? "   " : "│  "), lines);
        }
    }
}
