pluginManagement {
    includeBuild("build-logic")
}

rootProject.name = "testng-root"

plugins {
    id("com.gradle.develocity") version("4.5.0")
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

develocity {
    buildScan {
        termsOfUseUrl = "https://gradle.com/terms-of-service"
        termsOfUseAgree = "yes"
        val isCI = System.getenv("CI") != null
        publishing.onlyIf { isCI }
    }
}

// Sorted by name
include(":testng")
include(":testng-api")
include(":testng-bom")
include(":testng-cli")
include(":testng-collections")
include(":testng-core")
include(":testng-core-api")
include(":testng-otr")
include(":testng-reflection-utils")
include(":testng-reporters")
include(":testng-rewrite")
include(":testng-runner-api")
include(":testng-script")
include(":testng-test-kit")
include(":testng-test-osgi")
include(":testng-yaml")

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

for (project in rootProject.children) {
    project.apply {
        buildFileName = "${project.name}-build.gradle.kts"
    }
}
