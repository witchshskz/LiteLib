package example.plugin;

import io.github.witch.litelib.libraries.LibraryDeclaration;
import io.github.witch.litelib.libraries.LibraryPlan;

public final class ExtraLibraries implements LibraryDeclaration {
    @Override
    public void declare(LibraryPlan.Builder libraries) {
        libraries.library("org.apache.commons:commons-math3:3.6.1");
    }
}
