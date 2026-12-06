package io.github.witch.litelib.smoke;

import io.github.witch.litelib.libraries.LibraryDeclaration;
import io.github.witch.litelib.libraries.LibraryPlan;

public final class SmokeLibraries implements LibraryDeclaration {
    @Override
    public void declare(LibraryPlan.Builder libraries) {
        libraries.library("org.apache.commons:commons-collections4:4.4");
    }
}
