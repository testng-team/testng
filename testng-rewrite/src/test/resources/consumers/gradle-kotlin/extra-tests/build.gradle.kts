val extraTest = sourceSets.create("extraTest")

dependencies {
    "extraTestImplementation"("org.testng:testng:7.13.0")
    "extraTestImplementation"("org.testng:testng:7.13.0") {
        capabilities {
            requireCapability("org.testng:testng-yaml")
        }
    }
}

tasks.test {
    testClassesDirs = extraTest.output.classesDirs
    classpath = extraTest.runtimeClasspath
}
