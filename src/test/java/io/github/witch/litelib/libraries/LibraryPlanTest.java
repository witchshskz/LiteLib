package io.github.witch.litelib.libraries;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.StringReader;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LibraryPlanTest {
    @Test
    void yamlAndJavaProduceTheSamePlan() {
        var yaml = LibraryPlan.readYaml(new StringReader("""
                libraries:
                  - example:client:1.0
                  - example:client:1.0
                repositories:
                  company: https://repo.example.org/releases/
                exclusions:
                  - org.slf4j:slf4j-api
                """));
        assertEquals(LibraryPlan.builder().library("example:client:1.0")
                .repository("company", "https://repo.example.org/releases/")
                .exclude("org.slf4j:slf4j-api").build(), yaml);
    }

    @Test
    void detectsDirectVersionConflictsAcrossPlans() {
        var builder = LibraryPlan.builder().library("example:client:1.0");
        var conflict = LibraryPlan.builder().library("example:client:2.0").build();
        var error = assertThrows(IllegalArgumentException.class, () -> builder.include(conflict));
        assertTrue(error.getMessage().contains("example:client:1.0"));
        assertTrue(error.getMessage().contains("example:client:2.0"));
    }

    @Test
    void classifiersAreDifferentArtifacts() {
        assertEquals(2, LibraryPlan.builder().library("example:client:jar:linux:1.0")
                .library("example:client:jar:windows:1.0").build().libraries().size());
    }

    @Test
    void equivalentJarCoordinatesAreDeduplicated() {
        assertEquals(List.of("example:client:1.0"), LibraryPlan.builder()
                .library("example:client:1.0").library("example:client:jar:1.0").build().libraries());
    }

    @Test
    void directRecordConstructionAlsoRejectsVersionConflicts() {
        assertThrows(IllegalArgumentException.class, () -> new LibraryPlan(
                List.of("example:client:1.0", "example:client:2.0"), java.util.Map.of(), java.util.Set.of()));
    }

    @Test
    void snapshotsDoNotChangeWhenBuilderChanges() {
        var builder = LibraryPlan.builder().library("example:client:1.0");
        var plan = builder.build();
        builder.library("example:other:2.0");
        assertEquals(List.of("example:client:1.0"), plan.libraries());
        assertThrows(UnsupportedOperationException.class, () -> plan.libraries().clear());
        assertThrows(UnsupportedOperationException.class, () -> plan.repositories().put("x", "file:/x"));
        assertThrows(UnsupportedOperationException.class, () -> plan.exclusions().add("x:y"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "example:client", "example:client:1 0", "example:client:${version}",
            "example:client:LATEST", "example:client:RELEASE", "example:client:[1,2)", "example:client:+"})
    void rejectsInvalidOrFloatingCoordinates(String coordinates) {
        assertThrows(IllegalArgumentException.class, () -> LibraryPlan.builder().library(coordinates));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "[]", "libraries: client", "libraries: [123]", "libraries: null",
            "repositories: []", "repositories: {company: 123}", "unknown: []",
            "libraries: [example:client:1.0]\nlibraries: [example:client:2.0]"})
    void rejectsMalformedYaml(String yaml) {
        assertThrows(RuntimeException.class, () -> LibraryPlan.readYaml(new StringReader(yaml)));
    }

    @Test
    void refusesRepositoryIdConflictsAndReservedCentral() {
        var builder = LibraryPlan.builder().repository("company", "https://one.example/");
        assertThrows(IllegalArgumentException.class, () -> builder.repository("company", "https://two.example/"));
        assertThrows(IllegalArgumentException.class, () -> builder.repository("central", "https://repo.example/"));
        assertThrows(IllegalArgumentException.class, () -> builder.repository("relative", "repo/local"));
    }
}
