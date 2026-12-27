import buildlogic.VerifyPublishedPomDependencies

plugins {
    id("testng.published-java-library")
}

description = "OpenRewrite recipes that migrate a project to TestNG 8"

val testng7 = configurations.create("testng7") {
    description = "The class path of the code that the recipes migrate in the tests"
    isCanBeConsumed = false
    isCanBeResolved = true
}

val testng8 = configurations.create("testng8") {
    description = "The Maven repositories with the TestNG artifacts that the recipes add to a project"
    isCanBeConsumed = false
    isCanBeResolved = true
    isTransitive = false
    attributes {
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named("maven-repository"))
        attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL))
    }
}

dependencies {
    implementation(platform("org.openrewrite.recipe:rewrite-recipe-bom:3.37.0"))
    implementation("org.openrewrite:rewrite-java")
    implementation("org.openrewrite:rewrite-maven")
    implementation("org.openrewrite:rewrite-gradle")
    implementation("org.openrewrite:rewrite-toml")
    // The recipe that moves the assertions to AssertJ.
    runtimeOnly("org.openrewrite.recipe:rewrite-testing-frameworks")

    testImplementation(projects.testng)
    testImplementation("org.openrewrite:rewrite-test")
    // The parser for the Java version that runs the tests.
    testRuntimeOnly("org.openrewrite:rewrite-java-21")
    testRuntimeOnly("org.openrewrite:rewrite-java-25")

    testng7("org.testng:testng:7.13.0")
    testng7("com.google.inject:guice:6.0.0")

    testng8(projects.testng)
    testng8(projects.testngCli)
    testng8(projects.testngScript)
    testng8(projects.testngYaml)
}

// The parser of Kotlin scripts works only with the Kotlin compiler that OpenRewrite names. The Kotlin
// BOM of testng-test-kit asks for a later one.
configurations.testRuntimeClasspath {
    exclude("org.jetbrains.kotlin", "kotlin-bom")
}

// The recipes change a project to the version of TestNG that they are released with.
tasks.processResources {
    val versions = mapOf(
        "@testng.version@" to project.version.toString(),
        "@testng-asserts.version@" to libs.versions.testng.asserts.get(),
    )
    inputs.properties(versions)
    filesMatching("META-INF/rewrite/*.yml") {
        filter { line -> versions.entries.fold(line) { text, (token, value) -> text.replace(token, value) } }
    }
}

// OpenRewrite reads the names of the constructor parameters to give a recipe its options.
//
// The recipes run in the build of a project that still uses TestNG 7, so they support the same
// versions of Java as TestNG 7. The rest of TestNG 8 needs a later version.
tasks.compileJava {
    options.compilerArgs.add("-parameters")
    options.release = 11
}

tasks.jar {
    manifest {
        attributes("Automatic-Module-Name" to "org.testng.rewrite")
    }
}

val verifyPublishedPomDependencies =
    tasks.register<VerifyPublishedPomDependencies>("verifyPublishedPomDependencies") {
        pomFile.set(layout.file(
            tasks.named<GenerateMavenPom>("generatePomFileForMavenPublication").map { it.destination }
        ))
        expected.set(
            listOf(
                "org.jspecify:jspecify scope=compile optional=false",
                "org.openrewrite.recipe:rewrite-testing-frameworks scope=runtime optional=false",
                "org.openrewrite:rewrite-gradle scope=runtime optional=false",
                "org.openrewrite:rewrite-java scope=runtime optional=false",
                "org.openrewrite:rewrite-maven scope=runtime optional=false",
                "org.openrewrite:rewrite-toml scope=runtime optional=false",
            )
        )
    }

tasks.check {
    dependsOn(verifyPublishedPomDependencies)
}

tasks.test {
    (testFramework.options as TestNGOptions).suites("src/test/resources/testng.xml")
    // The samples are data, and their TestNG is not the one that runs these tests.
    val classpath: FileCollection = testng7
    inputs.files(classpath).withPropertyName("testng7").withNormalizer(ClasspathNormalizer::class.java)
    val repositories: FileCollection = testng8
    inputs.files(repositories).withPropertyName("testng8").withPathSensitivity(PathSensitivity.RELATIVE)
    val version = project.version.toString()
    inputs.property("testngVersion", version)
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        listOf(
            "-Dtestng.rewrite.testng7=${classpath.joinToString(File.pathSeparator)}",
            "-Dtestng.rewrite.testng8=${repositories.joinToString(File.pathSeparator)}",
            "-Dtestng.rewrite.version=$version",
        )
    })
}
