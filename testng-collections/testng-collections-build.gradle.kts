plugins {
    id("testng.java-library")
}

dependencies {
    // The current TestNG runs these tests. testng-core depends on this module, but the task graph has
    // no cycle: only the test tasks of this module need testng-core.
    testImplementation(projects.testngCore) {
        // This module is on the class path as directories already; its jar would be a second copy.
        exclude(group = "org.testng", module = "testng-collections")
    }
}
