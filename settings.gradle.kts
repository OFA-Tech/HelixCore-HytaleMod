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
include("demo")

// shortcut: builds ControlCore from the sibling checkout, since the API 2.6.0 HelixCore needs is not released yet;
// replace with the published net.ofatech:controlcore once ControlCore 0.22.0 is out (CI needs that).
val controlCore = file("../ControlCore-HytaleMod")
if (controlCore.isDirectory) {
    includeBuild(controlCore) {
        dependencySubstitution {
            substitute(module("net.ofatech:controlcore")).using(project(":"))
        }
    }
}
