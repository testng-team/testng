plugins {
    id("testng.java-library")
}

dependencies {
    implementation(projects.testngCollections)

    // The current TestNG runs these tests. See testng-collections-build.gradle.kts.
    testImplementation(projects.testngCore) {
        // This module is on the class path as directories already; its jar would be a second copy.
        exclude(group = "org.testng", module = "testng-reflection-utils")
    }
}
