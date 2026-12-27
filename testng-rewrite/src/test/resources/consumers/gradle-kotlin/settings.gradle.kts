pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

rootProject.name = "consumer"

include("catalog", "compile-only", "converter", "extra-tests", "kit", "runtime-only", "script", "yaml")

// The first project declares a type of JCommander. The next two depend on it, and only the first of
// them exports it. The last three use this type.
include("parameters", "exporting", "hiding", "own-parameters", "library-parameters", "not-transitive")
