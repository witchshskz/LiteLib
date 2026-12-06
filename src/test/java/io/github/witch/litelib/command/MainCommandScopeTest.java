package io.github.witch.litelib.command;

import io.github.witch.litelib.autoreg.AutoRegistrar;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class MainCommandScopeTest {
    @Test
    void selectsDirectAndNestedDescendantsWithoutSelectingTheRoot() {
        var scope = MainCommandScope.descendantsOf(Root.class);
        assertTrue(scope.test(Group.class));
        assertTrue(scope.test(Leaf.class));
        assertTrue(scope.test(DeepLeaf.class));
        assertFalse(scope.test(Root.class));
    }

    @Test
    void excludesOtherRootsTheirSubtreesAndNonCommands() {
        var scope = MainCommandScope.descendantsOf(Root.class);
        assertFalse(scope.test(OtherRoot.class));
        assertFalse(scope.test(OtherLeaf.class));
        assertFalse(scope.test(Unannotated.class));
        assertFalse(scope.test(WrongType.class));
        assertFalse(scope.test(String.class));
        assertFalse(scope.test(BaseCommand.class));
    }

    @Test
    void unrelatedCyclesAndUnannotatedAncestorsAreNotPartOfTheRoot() {
        var scope = MainCommandScope.descendantsOf(Root.class);
        assertFalse(scope.test(CycleA.class));
        assertFalse(scope.test(CycleB.class));
        assertFalse(scope.test(Orphan.class));
    }

    @Test
    void requiresAnExplicitRootAnnotation() {
        assertThrows(IllegalArgumentException.class, () -> MainCommandScope.descendantsOf(Unannotated.class));
        assertThrows(IllegalArgumentException.class, () -> MainCommandScope.descendantsOf(Group.class));
        assertThrows(NullPointerException.class, () -> MainCommandScope.descendantsOf(null));
    }

    @Test
    void autoRegAppliesOwnershipBeforeAnyRootOrForeignConstructorRuns() {
        var created = new ArrayList<Class<?>>();
        var commands = registrar().filter(MainCommandScope.descendantsOf(Root.class))
                .discover(BaseCommand.class, type -> {
                    created.add(type);
                    return AutoRegistrar.tryNoArgConstruct(type);
                });
        assertEquals(Set.of(Group.class, Leaf.class, DeepLeaf.class), Set.copyOf(created));
        assertEquals(3, commands.size());
    }

    @Test
    void customFiltersComposeWithRootOwnershipAndNoArgConstruction() {
        var commands = registrar().filter(type -> type != DeepLeaf.class)
                .filter(MainCommandScope.descendantsOf(Root.class)).discover(BaseCommand.class);
        assertEquals(Set.of(Group.class, Leaf.class), commands.stream().map(Object::getClass)
                .collect(java.util.stream.Collectors.toSet()));
    }

    @Test
    void defaultFactoriesCanBeReplacedForAnInjectedDescendant() {
        var commands = AutoRegistrar.create(getClass()).addPackages(getClass().getPackageName())
                .setScanner((loader, packages) -> Set.of(Injected.class, Root.class, OtherRoot.class))
                .filter(MainCommandScope.descendantsOf(Root.class))
                .discover(BaseCommand.class, type -> new Injected("service"));
        assertEquals(1, commands.size());
        assertEquals("service", ((Injected) commands.getFirst()).dependency);
    }

    @Test
    void missingScannedIntermediateParentsAreStillRejectedByTheTreeValidator() {
        var selected = AutoRegistrar.create(getClass()).addPackages(getClass().getPackageName())
                .setScanner((loader, packages) -> Set.of(SafeLeaf.class))
                .filter(MainCommandScope.descendantsOf(SafeRoot.class)).discover(BaseCommand.class);
        var nodes = new ArrayList<BaseCommand>(selected);
        nodes.add(new SafeRoot());
        assertThrows(IllegalArgumentException.class, () -> new CommandTree(nodes));
    }

    private AutoRegistrar registrar() {
        return AutoRegistrar.create(getClass()).addPackages(getClass().getPackageName())
                .setScanner((loader, packages) -> Set.of(Root.class, Group.class, Leaf.class, DeepLeaf.class,
                        OtherRoot.class, OtherLeaf.class, WrongType.class, Unannotated.class, CycleA.class, Orphan.class));
    }

    @CommandInfo(name = "root")
    public static class Root extends BaseCommand {
        public Root() { throw new AssertionError("The supplied root must not be reconstructed"); }
    }
    @CommandInfo(name = "group", parent = Root.class)
    public static class Group extends BaseCommand { }
    @CommandInfo(name = "leaf", parent = Group.class)
    public static class Leaf extends BaseCommand { }
    @CommandInfo(name = "deep", parent = Leaf.class)
    public static class DeepLeaf extends BaseCommand { }
    @CommandInfo(name = "other")
    public static class OtherRoot extends BaseCommand {
        public OtherRoot() { throw new AssertionError("A foreign root must not be constructed"); }
    }
    @CommandInfo(name = "other-leaf", parent = OtherRoot.class)
    public static class OtherLeaf extends BaseCommand {
        public OtherLeaf() { throw new AssertionError("A foreign subtree must not be constructed"); }
    }
    public static class Unannotated extends BaseCommand { }
    @CommandInfo(name = "wrong-type", parent = Root.class)
    public static class WrongType { }
    @CommandInfo(name = "cycle-a", parent = CycleB.class)
    public static class CycleA extends BaseCommand { }
    @CommandInfo(name = "cycle-b", parent = CycleA.class)
    public static class CycleB extends BaseCommand { }
    @CommandInfo(name = "orphan", parent = Unannotated.class)
    public static class Orphan extends BaseCommand { }
    @CommandInfo(name = "injected", parent = Root.class)
    public static class Injected extends BaseCommand {
        final String dependency;
        public Injected(String dependency) { this.dependency = dependency; }
    }
    @CommandInfo(name = "safe-root")
    public static class SafeRoot extends BaseCommand { }
    @CommandInfo(name = "safe-group", parent = SafeRoot.class)
    public static class SafeGroup extends BaseCommand { }
    @CommandInfo(name = "safe-leaf", parent = SafeGroup.class)
    public static class SafeLeaf extends BaseCommand { }
}
