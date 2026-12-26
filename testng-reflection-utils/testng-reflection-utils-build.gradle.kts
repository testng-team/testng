plugins {
    id("testng.java-library")
}

dependencies {
    implementation(projects.testngCollections)

    // The released artifact, not projects.testngCore, which depends on this module. See
    // testng-collections-build.gradle.kts: the classes of this module shadow the released ones.
    testImplementation("org.testng:testng:7.13.0")
}
