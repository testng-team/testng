dependencies {
    testImplementation(libs.testng)
    testImplementation(libs.testng) {
        capabilities {
            requireCapability("org.testng:testng-yaml")
        }
    }
}
