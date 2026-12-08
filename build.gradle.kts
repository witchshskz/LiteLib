import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor
import xyz.jpenilla.runpaper.task.RunServer
import java.time.Duration
import java.io.File
import org.gradle.process.CommandLineArgumentProvider

abstract class PluginSourceArguments : CommandLineArgumentProvider {
    @get:Classpath
    abstract val sources: ConfigurableFileCollection

    override fun asArguments(): List<String> = listOf(
        "-Dlitelib.plugin-sources=" + sources.files.joinToString(File.pathSeparator) { it.absolutePath }
    )
}

buildscript {
    repositories { mavenCentral() }
    dependencies { classpath("org.yaml:snakeyaml:2.2") }
}

plugins {
    id("java-library")
    id("maven-publish")
    id("xyz.jpenilla.run-paper") version "3.1.0"
}

val minecraftVersion = "1.21.11"
val commandApiVersion = "11.2.0"
val libraryManifest = providers.fileContents(
    layout.projectDirectory.file("src/main/resources/META-INF/litelib/libraries.yml")
).asText
val libraryMetadata = Yaml(SafeConstructor(LoaderOptions())).load<Map<String, Any>>(libraryManifest.get())
val sharedLibraries = (libraryMetadata["libraries"] as List<*>).map { it as String }
val sharedExclusions = (libraryMetadata["exclusions"] as? List<*>).orEmpty().map { (it as String).split(':') }
val sharedRepositories = (libraryMetadata["repositories"] as? Map<*, *>).orEmpty()
val commandApiPlugin = configurations.create("commandApiPlugin") {
    isCanBeConsumed = false
    isTransitive = false
}

repositories {
    mavenCentral()
    sharedRepositories.forEach { (id, url) ->
        maven(url as String) { name = id as String }
    }
    maven("https://repo.papermc.io/repository/maven-public/") {
        content {
            includeGroup("io.papermc.paper")
            includeGroup("com.mojang")
            includeModule("net.md-5", "bungeecord-chat")
        }
    }
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:$minecraftVersion-R0.1-SNAPSHOT")
    compileOnlyApi("dev.jorel:commandapi-paper-core:$commandApiVersion")
    sharedLibraries.forEach { coordinates ->
        api(coordinates) {
            sharedExclusions.forEach { exclude(group = it[0], module = it[1]) }
        }
    }

    testImplementation("io.papermc.paper:paper-api:$minecraftVersion-R0.1-SNAPSHOT")
    testImplementation("dev.jorel:commandapi-paper-core:$commandApiVersion")
    testImplementation(platform("org.junit:junit-bom:5.14.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    add(commandApiPlugin.name, "dev.jorel:commandapi-paper-plugin:$commandApiVersion")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(21)
    withSourcesJar()
    withJavadocJar()
}

listOf("sourcesJar", "javadocJar").forEach { name ->
    tasks.named<Jar>(name) {
        from(listOf("LICENSE", "NOTICE")) { into("META-INF") }
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(21)
}

tasks.withType<Javadoc>().configureEach {
    options.encoding = "UTF-8"
    (options as StandardJavadocDocletOptions).addBooleanOption("Xdoclint:all,-missing", true)
}

tasks.processResources {
    val metadata = mapOf(
        "version" to project.version.toString(),
        "description" to project.description.orEmpty()
    )
    inputs.properties(metadata)
    filteringCharset = "UTF-8"
    filesMatching("paper-plugin.yml") {
        expand(metadata)
    }
    from(listOf("LICENSE", "NOTICE")) { into("META-INF") }
}

tasks.test {
    useJUnitPlatform()
}

val documentation = sourceSets.create("docs") {
    compileClasspath += sourceSets.main.get().output + configurations.compileClasspath.get()
}
tasks.named("check") {
    dependsOn(documentation.compileJavaTaskName)
}

tasks.runServer {
    minecraftVersion(minecraftVersion)
    pluginJars.from(commandApiPlugin)
    val declaredPlugins = pluginJars
    jvmArgumentProviders.add(objects.newInstance<PluginSourceArguments>().apply {
        sources.from(tasks.jar, declaredPlugins)
    })
    jvmArgs("-Xms2G", "-Xmx2G", "-Dcom.mojang.eula.agree=true")
}

val smokeTest = sourceSets.create("smokeTest") {
    compileClasspath += sourceSets.main.get().output + configurations.compileClasspath.get()
}
val smokeTestPluginJar = tasks.register<Jar>("smokeTestPluginJar") {
    archiveBaseName.set("LiteLibSmoke")
    from(smokeTest.output)
}
val smokeDirectory = layout.buildDirectory.dir("paper-smoke")
val smokeResult = smokeDirectory.map { it.file("plugins/LiteLibSmoke/result.txt") }
val prepareSmokeServer = tasks.register<Copy>("prepareSmokeServer") {
    val resultFile = smokeResult
    from("src/smokeTest/server")
    into(smokeDirectory)
    doNotTrackState("Reset the result for each smoke test")
    doLast { resultFile.get().asFile.delete() }
}
tasks.register<RunServer>("smokeTestServer") {
    val resultFile = smokeResult
    group = "verification"
    description = "Verifies library sharing, AutoReg and command lifecycle on a real Paper server"
    dependsOn(prepareSmokeServer)
    minecraftVersion(minecraftVersion)
    providers.gradleProperty("paperServerJar").orNull?.let { serverJar(file(it)) }
    runDirectory.set(smokeDirectory)
    pluginJars.from(tasks.jar, smokeTestPluginJar, commandApiPlugin)
    providers.gradleProperty("smokeExtraPluginJar").orNull?.let { pluginJars.from(file(it)) }
    val declaredPlugins = pluginJars
    jvmArgumentProviders.add(objects.newInstance<PluginSourceArguments>().apply {
        sources.from(declaredPlugins)
    })
    jvmArgs("-Xms256M", "-Xmx768M", "-Dterminal.jline=false", "-Dterminal.ansi=false",
        "-Djava.io.tmpdir=${smokeDirectory.get().dir("tmp").asFile.absolutePath}")
    timeout.set(Duration.ofMinutes(3))
    doLast {
        check(resultFile.get().asFile.exists() && resultFile.get().asFile.readText().trim() == "ok") {
            "Paper smoke test failed; see build/paper-smoke/logs/latest.log"
        }
    }
}

publishing {
    publications {
        create<MavenPublication>("mavenJava") {
            from(components["java"])
            pom {
                name.set("LiteLib")
                description.set(project.description)
                url.set("https://github.com/witchshskz/LiteLib")
                licenses {
                    license {
                        name.set("MIT License")
                        url.set("https://opensource.org/license/mit")
                        distribution.set("repo")
                    }
                }
            }
        }
    }
}
