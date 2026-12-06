package io.github.witch.litelib.command;

import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CommandTreeTest {
    @Test
    void constructsMultipleRootsAndArbitrarilyNestedChildrenIndependentOfInputOrder() {
        var tree = new CommandTree(List.of(new Spawn(), new Admin(), new Root(), new Other()));
        assertEquals(List.of("bots", "other"), tree.roots.stream().map(node -> node.name).toList());
        var admin = tree.roots.getFirst().children.getFirst();
        assertEquals("bots admin spawn", admin.children.getFirst().path());
        assertEquals(List.of("b"), tree.roots.getFirst().aliases);
    }

    @Test
    void permissionsAndRuntimeRequirementsAreInheritedByEveryDescendant() {
        var node = new CommandTree(List.of(new Root(), new Admin(), new Spawn())).roots.getFirst();
        var leaf = node.children.getFirst().children.getFirst();
        assertFalse(leaf.canUse(sender(Set.of("bots.spawn"))));
        assertFalse(leaf.canUse(sender(Set.of("bots.use", "bots.spawn"))));
        assertTrue(leaf.canUse(sender(Set.of("bots.use", "bots.admin", "bots.spawn"))));
        node.requirement = sender -> false;
        assertFalse(leaf.canUse(sender(Set.of("bots.use", "bots.admin", "bots.spawn"))));
    }

    @Test
    void rejectsOrphansCyclesAndUnannotatedNodes() {
        assertThrows(IllegalArgumentException.class, () -> new CommandTree(List.of(new Spawn())));
        assertThrows(IllegalArgumentException.class, () -> new CommandTree(List.of(new CycleA(), new CycleB())));
        assertThrows(IllegalArgumentException.class, () -> new CommandTree(List.of(new Unannotated())));
    }

    @Test
    void rejectsDuplicateClassesAndRootLabelsIncludingAliases() {
        assertThrows(IllegalArgumentException.class, () -> new CommandTree(List.of(new Root(), new Root())));
        assertThrows(IllegalArgumentException.class, () -> new CommandTree(List.of(new Root(), new RootAliasCollision())));
    }

    @Test
    void rejectsSiblingCollisionsAndReservedHelpLabels() {
        assertThrows(IllegalArgumentException.class, () -> new CommandTree(List.of(new Root(), new Admin(), new AdminCollision())));
        assertThrows(IllegalArgumentException.class, () -> new CommandTree(List.of(new Root(), new HelpCollision())));
    }

    @Test
    void rejectsInvalidLabelsAndEmptyTrees() {
        assertThrows(IllegalArgumentException.class, () -> new CommandTree(List.of(new Invalid())));
        assertThrows(IllegalArgumentException.class, () -> new CommandTree(List.of()));
    }

    private static CommandSender sender(Set<String> permissions) {
        return (CommandSender) Proxy.newProxyInstance(CommandSender.class.getClassLoader(), new Class<?>[] {CommandSender.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("hasPermission")) return permissions.contains(args[0]);
                    if (method.getName().equals("toString")) return "TestSender";
                    throw new UnsupportedOperationException(method.toString());
                });
    }

    @CommandInfo(name = "Bots", aliases = "B", permission = "bots.use")
    public static class Root extends BaseCommand { }
    @CommandInfo(name = "admin", parent = Root.class, permission = "bots.admin")
    public static class Admin extends BaseCommand { }
    @CommandInfo(name = "spawn", parent = Admin.class, permission = "bots.spawn")
    public static class Spawn extends BaseCommand { }
    @CommandInfo(name = "other")
    public static class Other extends BaseCommand { }
    @CommandInfo(name = "cycle-a", parent = CycleB.class)
    public static class CycleA extends BaseCommand { }
    @CommandInfo(name = "cycle-b", parent = CycleA.class)
    public static class CycleB extends BaseCommand { }
    public static class Unannotated extends BaseCommand { }
    @CommandInfo(name = "another", aliases = "b")
    public static class RootAliasCollision extends BaseCommand { }
    @CommandInfo(name = "another", aliases = "admin", parent = Root.class)
    public static class AdminCollision extends BaseCommand { }
    @CommandInfo(name = "help", parent = Root.class)
    public static class HelpCollision extends BaseCommand { }
    @CommandInfo(name = "has space")
    public static class Invalid extends BaseCommand { }
}
