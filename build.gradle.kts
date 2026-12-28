import java.time.Duration
import java.util.zip.ZipFile
plugins {
    java
    `maven-publish`
    id("com.azuredoom.hytale-tools") version "1.0.51"
    id("com.diffplug.spotless") version "8.10.4"
}

fun prop(name: String): String = project.property(name).toString()

group = prop("group")
version = prop("version")

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(prop("java_version").toInt()))
    withSourcesJar()
    withJavadocJar()
}

hytaleTools {
    javaVersion = prop("java_version").toInt()
    hytaleVersion = prop("hytale_version")
    manifestServerVersion = prop("manifestServerVersion")
    manifestGroup = prop("manifest_group")
    modId = prop("mod_id")
    modDescription = prop("mod_description")
    modUrl = prop("mod_url")
    mainClass = prop("main_class")
    modCredits = prop("mod_author")
    manifestDependencies = prop("manifest_dependencies")
    manifestOptionalDependencies = prop("manifest_opt_dependencies")
    disabledByDefault = prop("disabled_by_default").toBoolean()
    includesPack = prop("includes_pack").toBoolean()
    patchline = prop("patchline")
    injectServerJavadocsIntoSources = prop("injectServerJavadocsIntoSources").toBoolean()
    generateAssetsBinary = prop("generateAssetsBinary").toBoolean()
    // Code of another project that the plugin packs into the jar by default. We do not use it.
    bundleAssetEditorRuntime = false
    findProperty("hytaleHomeOverride")?.let { hytaleHomeOverride = it.toString() }
}

repositories {
    mavenCentral()
    // Both are replaced by a sibling checkout where there is one (settings.gradle.kts). GitHub's build has none: it
    // puts ScienceCore in the local repository itself and takes the released ControlCore, which asks for a login.
    mavenLocal {
        content { includeModule("net.ofatech", "sciencecore") }
    }
    maven {
        name = "ControlCoreReleases"
        url = uri("https://maven.pkg.github.com/OFA-Tech/ControlCore-HytaleMod")
        credentials {
            username = System.getenv("GITHUB_ACTOR")
            password = System.getenv("GITHUB_TOKEN")
        }
        content { includeModule("net.ofatech", "controlcore") }
    }
}

spotless {
    java {
        target("src/*/java/**/*.java")
        palantirJavaFormat()
        removeUnusedImports()
        trimTrailingWhitespace()
        endWithNewline()
    }
}

// The few types of other mods our links use, to compile against; never in the jar.
val stubs: SourceSet by sourceSets.creating

dependencies {
    compileOnly(stubs.output)
    testImplementation(stubs.output)

    // ControlCore is its own mod on the server, so it is not bundled.
    compileOnly("net.ofatech:controlcore:${prop("controlcore_version")}")
    testImplementation("net.ofatech:controlcore:${prop("controlcore_version")}")
    // Loads ControlCore in the dev server (runServer) on the shared class path; vineMod would hide its classes.
    vineImplementation("net.ofatech:controlcore:${prop("controlcore_version")}")

    // Optional on the server: only its link names its types, and it is never bundled.
    compileOnly("net.ofatech:sciencecore:${prop("sciencecore_version")}")
    testImplementation("net.ofatech:sciencecore:${prop("sciencecore_version")}")

    // Shipped by the Hytale server, so it is not bundled.
    // The server's own version, held there: 2.14.0 writes an Instant and the server's Gson cannot.
    compileOnly("com.google.code.gson:gson:2.13.2")
    testImplementation("com.google.code.gson:gson") { version { strictly("2.13.2") } }

    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("org.assertj:assertj-core:3.27.7")
    testImplementation("com.tngtech.archunit:archunit-junit5:1.5.1")
}

// A test builds ControlCore's real Guide, whose class names an annotation that is not on our path.
tasks.named<JavaCompile>("compileTestJava") {
    options.compilerArgs.add("-Xlint:-classfile")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Xlint:-processing"))
    if (providers.gradleProperty("strict").isPresent) {
        options.compilerArgs.add("-Werror")
    }
}

tasks.withType<Javadoc>().configureEach {
    (options as StandardJavadocDocletOptions).addStringOption("Xdoclint:-missing", "-quiet")
}

tasks.test {
    useJUnitPlatform()
    // A test that loops for ever ignores interrupts, so only ending the whole run stops it. A run takes seconds.
    timeout.set(Duration.ofMinutes(2))
    // WikiTest reads the wiki pages, so a wiki edit must run the tests again.
    inputs.dir("wiki").withPropertyName("wiki").withPathSensitivity(PathSensitivity.RELATIVE)
}

// The run directory holds the server's log lock files (run/logs/*.lck), which Windows will not let Gradle
// hash while a server runs or after one crashed.
tasks.matching { it.name == "prepareRunServer" }.configureEach {
    doNotTrackState("The run directory contains locked server log files")
}

tasks.named<Jar>("jar") {
    archiveBaseName.set(prop("mod_name"))
    archiveVersion.set(prop("version"))
}

// The MIT license asks for its text in every copy.
tasks.withType<Jar>().configureEach {
    from("LICENSE") { into("META-INF") }
}

// We ship no library: a class from anywhere else is someone's code going out without its licence.
val checkJar by tasks.registering {
    val jar = tasks.named<Jar>("jar").flatMap { it.archiveFile }
    val license = layout.projectDirectory.file("LICENSE").asFile
    inputs.files(jar, license)
    doLast {
        ZipFile(jar.get().asFile).use { zip ->
            val packed = zip.getEntry("META-INF/LICENSE")?.let { zip.getInputStream(it).readBytes() }
            check(packed != null && packed.contentEquals(license.readBytes())) {
                "The jar must hold the project's LICENSE as META-INF/LICENSE"
            }
            val foreign = zip.entries().asSequence().map { it.name }
                .filter { it.endsWith(".class") && !it.startsWith("net/ofatech/helixcore/") }.toList()
            check(foreign.isEmpty()) { "The jar must hold only our own classes, not $foreign" }
        }
    }
}

tasks.check {
    dependsOn(checkJar)
}

publishing {
    publications {
        create<MavenPublication>("mod") {
            artifactId = prop("mod_id").lowercase()
            // Only the jars: the Hytale tooling adds a dev-only runtime dependency that mods must not inherit.
            artifact(tasks.named("jar"))
            artifact(tasks.named("sourcesJar"))
            artifact(tasks.named("javadocJar"))
            pom {
                name.set(prop("mod_name"))
                description.set(prop("mod_description"))
                url.set(prop("mod_url"))
                licenses {
                    license { name.set(prop("mod_license")) }
                }
            }
        }
    }
    repositories {
        maven {
            name = "GitHubPackages"
            url = uri("https://maven.pkg.github.com/${prop("github_repository")}")
            credentials {
                username = System.getenv("GITHUB_ACTOR")
                password = System.getenv("GITHUB_TOKEN")
            }
        }
    }
}

// The dev server's data folder is src/main/resources, so what it writes there must never ship in the jar.
tasks.processResources {
    exclude("packs/**", "*.tsv", "flags.txt", "groups.json", "homes.json", "bonds.json")
}
