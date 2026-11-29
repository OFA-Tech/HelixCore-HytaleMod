// A second, tiny mod that uses only HelixCore's and ControlCore's public APIs: the worked example for mod authors,
// and what makes HelixCore testable in a dev server (./gradlew :demo:runServer).
plugins {
    java
    id("com.azuredoom.hytale-tools")
}

fun prop(name: String): String = project.property(name).toString()

group = prop("group")
version = prop("version")

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(prop("java_version").toInt()))
}

hytaleTools {
    javaVersion = prop("java_version").toInt()
    hytaleVersion = prop("hytale_version")
    manifestServerVersion = prop("manifestServerVersion")
    manifestGroup = prop("manifest_group")
    modId = "HelixCoreDemo"
    modDescription = "Example abilities and a combo built on HelixCore."
    modUrl = prop("mod_url")
    mainClass = "net.ofatech.helixdemo.Main"
    modCredits = prop("mod_author")
    manifestDependencies = "OFATech:HelixCore=*,OFATech:ControlCore=>=0.21.0"
    manifestOptionalDependencies = ""
    disabledByDefault = false
    includesPack = false
    patchline = prop("patchline")
    injectServerJavadocsIntoSources = false
    generateAssetsBinary = false
    findProperty("hytaleHomeOverride")?.let { hytaleHomeOverride = it.toString() }
}

repositories {
    mavenCentral()
}

dependencies {
    compileOnly(project(":"))
    compileOnly("net.ofatech:controlcore:${prop("controlcore_version")}")
    vineImplementation(project(":"))
    vineImplementation("net.ofatech:controlcore:${prop("controlcore_version")}")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Xlint:-processing"))
    if (providers.gradleProperty("strict").isPresent) {
        options.compilerArgs.add("-Werror")
    }
}

tasks.matching { it.name == "prepareRunServer" }.configureEach {
    doNotTrackState("The run directory contains locked server log files")
}

tasks.named<Jar>("jar") {
    archiveBaseName.set("HelixCoreDemo")
}
