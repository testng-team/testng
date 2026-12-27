pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

rootProject.name = "consumer"

include("catalog", "compile-only", "converter", "extra-tests", "kit", "runtime-only", "script", "yaml")

// The first project declares a type of JCommander. Only the second one depends on it.
include("parameters", "own-parameters", "library-parameters")
