plugins {
    id("testng.java-platform")
}

// This is a convenience artifact to add dependencies to all the API jars
javaPlatform.allowDependencies()

dependencies {
    api(libs.testng.asserts)
    api(projects.testngCoreApi)
}
