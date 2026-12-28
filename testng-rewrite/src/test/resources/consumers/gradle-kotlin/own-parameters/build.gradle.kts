// With a version here, OpenRewrite resolves the class path again after the change.
dependencies {
    testImplementation(project(":exporting"))
    testImplementation("org.testng:testng:7.13.0")
}
