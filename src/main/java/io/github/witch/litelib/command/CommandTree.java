package io.github.witch.litelib.command;

import org.bukkit.command.CommandSender;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/** Validates the entire graph before any command is published to the server. */
final class CommandTree {
    final List<Node> roots;

    CommandTree(Collection<? extends BaseCommand> commands) {
        if (commands.isEmpty()) {
            throw new IllegalArgumentException("A command tree must contain at least one node");
        }
        Map<Class<?>, Node> nodes = new LinkedHashMap<>();
        for (BaseCommand command : commands) {
            Objects.requireNonNull(command, "command");
            Class<?> type = command.getClass();
            var info = type.getDeclaredAnnotation(CommandInfo.class);
            if (info == null) {
                throw new IllegalArgumentException("Command class must declare @CommandInfo: " + type.getName());
            }
            if (nodes.putIfAbsent(type, new Node(command, info)) != null) {
                throw new IllegalArgumentException("Command class is registered twice: " + type.getName());
            }
        }
        var roots = new ArrayList<Node>();
        for (var node : nodes.values()) {
            if (node.info.parent() == BaseCommand.class) {
                roots.add(node);
            } else {
                node.parent = nodes.get(node.info.parent());
                if (node.parent == null) {
                    throw new IllegalArgumentException("Missing parent " + node.info.parent().getName()
                            + " for " + node.command.getClass().getName());
                }
                node.parent.children.add(node);
            }
        }
        for (var node : nodes.values()) {
            Set<Node> ancestors = new HashSet<>();
            for (var ancestor = node; ancestor != null; ancestor = ancestor.parent) {
                if (!ancestors.add(ancestor)) {
                    throw new IllegalArgumentException("Command parent cycle involving " + ancestor.command.getClass().getName());
                }
            }
            validateSiblings(node.children, true);
        }
        validateSiblings(roots, false);
        this.roots = List.copyOf(roots);
    }

    private static void validateSiblings(List<Node> nodes, boolean reserveHelp) {
        Set<String> labels = new HashSet<>();
        if (reserveHelp) {
            labels.add("help");
        }
        for (var node : nodes) {
            for (String label : node.labels()) {
                if (!labels.add(label)) {
                    throw new IllegalArgumentException("Duplicate or reserved command label '" + label + "' at /" + node.path());
                }
            }
        }
        nodes.sort(Comparator.comparing(node -> node.name));
    }

    static final class Node {
        final BaseCommand command;
        final CommandInfo info;
        final String name;
        final List<String> aliases;
        final List<Node> children = new ArrayList<>();
        Predicate<CommandSender> requirement = sender -> true;
        Node parent;

        Node(BaseCommand command, CommandInfo info) {
            this.command = command;
            this.info = info;
            this.name = label(info.name());
            this.aliases = java.util.Arrays.stream(info.aliases()).map(Node::label).toList();
            if (!info.permission().equals(info.permission().strip()) || info.permission().contains(" ")) {
                throw new IllegalArgumentException("Invalid permission on " + command.getClass().getName());
            }
        }

        List<String> labels() {
            var labels = new ArrayList<>(aliases);
            labels.addFirst(name);
            return labels;
        }

        String path() {
            return parent == null ? name : parent.path() + ' ' + name;
        }

        boolean canUse(CommandSender sender) {
            return (parent == null || parent.canUse(sender))
                    && (info.permission().isEmpty() || sender.hasPermission(info.permission()))
                    && requirement.test(sender);
        }

        private static String label(String value) {
            String label = value.toLowerCase(Locale.ROOT);
            if (!label.matches("[a-z0-9][a-z0-9_-]*")) {
                throw new IllegalArgumentException("Invalid command label: " + value);
            }
            return label;
        }
    }
}
