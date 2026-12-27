plugins {
    id("testng.published-java-platform")
}

description = "The versions of the TestNG artifacts that work together"

// Only the published artifacts. The other modules are merged into testng.jar.
dependencies {
    constraints {
        api(projects.testng)
        // Has its own version, because it is released from its own repository.
        api(libs.testng.asserts)
        api(projects.testngCli)
        api(projects.testngRewrite)
        api(projects.testngScript)
        api(projects.testngYaml)
    }
}
