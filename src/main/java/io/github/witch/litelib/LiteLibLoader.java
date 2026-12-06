package io.github.witch.litelib;

import io.github.witch.litelib.libraries.LibraryPlan;
import io.github.witch.litelib.libraries.LibraryRequests;
import io.papermc.paper.plugin.loader.PluginClasspathBuilder;
import io.papermc.paper.plugin.loader.PluginLoader;
import io.papermc.paper.plugin.loader.library.impl.MavenLibraryResolver;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.graph.Dependency;
import org.eclipse.aether.graph.Exclusion;
import org.eclipse.aether.repository.RemoteRepository;
import org.eclipse.aether.util.artifact.JavaScopes;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Resolves the shared plan once, before Paper constructs any consuming plugins. */
public final class LiteLibLoader implements PluginLoader {
    @Override
    public void classloader(PluginClasspathBuilder builder) {
        LibraryPlan defaults;
        try (var input = LiteLibLoader.class.getResourceAsStream('/' + LibraryRequests.YAML_RESOURCE)) {
            if (input == null) {
                throw new IllegalStateException("Missing LiteLib library YAML");
            }
            defaults = LibraryPlan.readYaml(new InputStreamReader(input, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read LiteLib library YAML", e);
        }
        var context = builder.getContext();
        var localManifest = context.getDataDirectory().resolve("libraries.yml");
        if (Files.exists(localManifest)) {
            try (var reader = Files.newBufferedReader(localManifest, StandardCharsets.UTF_8)) {
                defaults = LibraryPlan.builder().include(defaults).include(LibraryPlan.readYaml(reader)).build();
            } catch (IOException e) {
                throw new UncheckedIOException("Could not read " + localManifest, e);
            }
        }
        var plan = LibraryRequests.collect(context.getDataDirectory().toAbsolutePath().getParent(),
                context.getPluginSource(), defaults);
        context.getLogger().info("Resolving {} shared Maven libraries", plan.libraries().size());
        var resolver = new MavenLibraryResolver();
        resolver.addRepository(new RemoteRepository.Builder(
                "central", "default", MavenLibraryResolver.MAVEN_CENTRAL_DEFAULT_MIRROR).build());
        plan.repositories().forEach((id, url) -> resolver.addRepository(
                new RemoteRepository.Builder(id, "default", url).build()));
        var exclusions = plan.exclusions().stream().map(coordinates -> {
            String[] parts = coordinates.split(":");
            return new Exclusion(parts[0], parts[1], "*", "*");
        }).toList();
        for (String coordinates : plan.libraries()) {
            resolver.addDependency(new Dependency(new DefaultArtifact(coordinates), JavaScopes.RUNTIME, false, exclusions));
        }
        builder.addLibrary(resolver);
    }
}
