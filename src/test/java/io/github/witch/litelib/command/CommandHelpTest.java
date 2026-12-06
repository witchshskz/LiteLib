package io.github.witch.litelib.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CommandHelpTest {
    @Test
    void hidesAnEntireSubtreeWhenAnAncestorRequirementFails() {
        var root = new CommandTree(List.of(new Root(), new Group(), new Leaf())).roots.getFirst();
        root.children.getFirst().requirement = sender -> false;
        var messages = new ArrayList<Component>();
        CommandHelp.send(root, sender(messages, true), 1);
        String output = messages.stream().map(CommandHelpTest::plain).reduce("", String::concat);
        assertFalse(output.contains("hidden"));
        assertFalse(output.contains("leaf"));
        assertTrue(output.contains("No available subcommands"));
    }

    @Test
    void hidesPermissionDeniedNodesAndKeepsNativeSuggestionActions() {
        var root = new CommandTree(List.of(new Root(), new Group(), new Leaf())).roots.getFirst();
        var denied = new ArrayList<Component>();
        CommandHelp.send(root, sender(denied, false), 1);
        assertTrue(denied.stream().map(CommandHelpTest::plain).noneMatch(text -> text.contains("hidden")));
        var allowed = new ArrayList<Component>();
        CommandHelp.send(root, sender(allowed, true), 100);
        assertTrue(allowed.stream().map(CommandHelpTest::plain).anyMatch(text -> text.contains("/root hidden leaf")));
        assertTrue(allowed.stream().anyMatch(CommandHelpTest::hasSuggestAction));
        assertTrue(plain(allowed.getFirst()).contains("1/1"));
    }

    private static CommandSender sender(List<Component> messages, boolean allowed) {
        return (CommandSender) Proxy.newProxyInstance(CommandSender.class.getClassLoader(), new Class<?>[] {CommandSender.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("hasPermission")) return allowed;
                    if (method.getName().equals("sendMessage") && args.length == 1 && args[0] instanceof Component message) {
                        messages.add(message);
                        return null;
                    }
                    throw new UnsupportedOperationException(method.toString());
                });
    }

    private static String plain(Component component) {
        return (component instanceof TextComponent text ? text.content() : "")
                + component.children().stream().map(CommandHelpTest::plain).reduce("", String::concat);
    }

    private static boolean hasSuggestAction(Component component) {
        return component.clickEvent() != null && component.clickEvent().action() == ClickEvent.Action.SUGGEST_COMMAND
                || component.children().stream().anyMatch(CommandHelpTest::hasSuggestAction);
    }

    @CommandInfo(name = "root")
    public static class Root extends BaseCommand { }
    @CommandInfo(name = "hidden", parent = Root.class, permission = "secret")
    public static class Group extends BaseCommand { }
    @CommandInfo(name = "leaf", parent = Group.class)
    public static class Leaf extends BaseCommand { }
}
