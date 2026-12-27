dependencies {
    testImplementation(libs.testng)
    testRuntimeOnly("org.apache-extras.beanshell:bsh:2.0b6")
}

// Only the suite in ScriptTest runs the nested class.
tasks.test {
    exclude("**/*$*")
}
