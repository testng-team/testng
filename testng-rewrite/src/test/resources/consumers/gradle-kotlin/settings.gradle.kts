pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

rootProject.name = "consumer"

include("catalog", "compile-only", "converter", "extra-tests", "kit", "runtime-only", "script", "yaml")
