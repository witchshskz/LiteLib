package io.github.witch.litelib.libraries;

/**
 * A startup declaration discovered through Java ServiceLoader in a consumer plugin JAR.
 * Implementations need a public no-argument constructor and must only depend on
 * the JDK, Paper and LiteLib's declaration types. They run before plugin creation,
 * in a temporary classloader; plugin instances and static state are unavailable.
 */
@FunctionalInterface
public interface LibraryDeclaration {
    void declare(LibraryPlan.Builder libraries);
}
