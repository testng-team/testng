// This source set does not see the type that the main source set declares.
val extraTest = sourceSets.create("extraTest")

dependencies {
    "extraTestImplementation"("org.testng:testng:7.13.0")
}

tasks.test {
    testClassesDirs = extraTest.output.classesDirs
    classpath = extraTest.runtimeClasspath
}
