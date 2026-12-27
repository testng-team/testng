dependencies {
    testImplementation(libs.testng)
    testRuntimeOnly(libs.testng) {
        capabilities {
            requireCapability("org.testng:testng-yaml")
        }
    }
}
