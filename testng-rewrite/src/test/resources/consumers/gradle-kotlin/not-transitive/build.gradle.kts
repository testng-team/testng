// The project exports the type, but this dependency leaves out what the project brings.
dependencies {
    testImplementation(project(":exporting")) { isTransitive = false }
    testImplementation("org.testng:testng:7.13.0")
}
