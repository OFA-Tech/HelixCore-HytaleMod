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

// Builds ControlCore from the sibling checkout: GitHub Packages asks for a login even to read a public package.
// The -api-0.27 copy has the coming ControlCore version; GitHub's build has only the normal checkout.
val controlCore = file("../ControlCore-HytaleMod-api-0.27").takeIf { it.isDirectory } ?: file("../ControlCore-HytaleMod")
if (controlCore.isDirectory) {
    includeBuild(controlCore) {
        dependencySubstitution {
            substitute(module("net.ofatech:controlcore")).using(project(":"))
        }
    }
}

// ScienceCore the same way, for the optional link. The -hx folder is this mod's fixed copy, at 6eb9983.
listOf("../ScienceCore-HytaleMod-hx", "../ScienceCore-HytaleMod").map(::file).firstOrNull { it.isDirectory }?.let {
    includeBuild(it) {
        dependencySubstitution { substitute(module("net.ofatech:sciencecore")).using(project(":")) }
    }
}
