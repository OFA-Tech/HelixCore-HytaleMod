pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        maven {
            name = "AzureDoom Maven"
            url = uri("https://maven.azuredoom.com/mods")
        }
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = providers.gradleProperty("mod_name").get()

// ScienceCore is built from a sibling copy too, for the optional link. The -hx folder is this mod's fixed copy, at the commit CI pins.
listOf("../ScienceCore-HytaleMod-hx", "../ScienceCore-HytaleMod").map(::file).firstOrNull { it.isDirectory }?.let {
    includeBuild(it) {
        dependencySubstitution { substitute(module("net.ofatech:sciencecore")).using(project(":")) }
    }
}

// For development, builds ControlCore from a sibling checkout: GitHub Packages asks for a login even to read a public
// package. The -api-hx folder is this mod's fixed copy, at v0.29.0. GitHub's build has no sibling (see build.gradle.kts).
val controlCore = file("../ControlCore-HytaleMod-api-hx").takeIf { it.isDirectory } ?: file("../ControlCore-HytaleMod")
if (controlCore.isDirectory) {
    includeBuild(controlCore) {
        dependencySubstitution {
            substitute(module("net.ofatech:controlcore")).using(project(":"))
        }
    }
}
