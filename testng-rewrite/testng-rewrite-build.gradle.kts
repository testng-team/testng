import buildlogic.VerifyPublishedPomDependencies
import org.gradle.kotlin.dsl.support.serviceOf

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
    testImplementation("org.openrewrite.recipe:rewrite-migrate-java")
    // The parser for the Java version that runs the tests.
    testRuntimeOnly("org.openrewrite:rewrite-java-21")
    testRuntimeOnly("org.openrewrite:rewrite-java-25")

    testng7("org.testng:testng:7.13.0")
    testng7("com.google.inject:guice:6.0.0")

    testng8(projects.testng)
    testng8(projects.testngCli)
    testng8(projects.testngScript)
    testng8(projects.testngYaml)
    testng8(projects.testngRewrite)
}

// The parser of Kotlin scripts works only with the Kotlin compiler that OpenRewrite names. The Kotlin
// BOM of testng-test-kit asks for a later one.
configurations.testRuntimeClasspath {
    exclude("org.jetbrains.kotlin", "kotlin-bom")
}

// The version of testng-cli-jcommander that the migration adds. It is empty until a version is published.
val cliJCommanderVersion = providers.gradleProperty("testng-cli-jcommander.version").map { it.trim() }.orElse("")

// The recipes change a project to the version of TestNG that they are released with.
tasks.processResources {
    val versions = mapOf(
        "@testng.version@" to project.version.toString(),
        "@testng-asserts.version@" to libs.versions.testng.asserts.get(),
        "@testng-cli-jcommander.version@" to cliJCommanderVersion.get(),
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

// A recipe adds only a dependency that it can download. This empty artifact replaces testng-cli-jcommander
// in the tests, so that they need no published version of it.
val cliJCommanderStubVersion = "0-stub"
val cliJCommanderStub = tasks.register<Jar>("cliJCommanderStub") {
    archiveBaseName = "testng-cli-jcommander"
    archiveVersion = cliJCommanderStubVersion
    destinationDirectory = layout.buildDirectory.dir("cli-jcommander-stub")
}

// In a directory, OpenRewrite reads only the layout of ~/.m2/repository, where the name of a snapshot
// has no timestamp. Gradle writes the layout of a server.
val testRepository = tasks.register<Sync>("testRepository") {
    description = "Copies the artifacts of this build to a Maven repository for the tests"
    from(testng8) {
        // OpenRewrite skips a POM that has no jar next to it.
        include("**/*.pom", "**/*.jar")
        exclude("**/*-sources.jar", "**/*-javadoc.jar")
    }
    eachFile {
        val (artifact, directory) = relativePath.segments.takeLast(3)
        relativePath = relativePath.replaceLastName("$artifact-$directory.${name.substringAfterLast('.')}")
    }
    into("org/testng/testng-cli-jcommander/$cliJCommanderStubVersion") {
        from(cliJCommanderStub)
        from("src/test/cli-jcommander-stub")
    }
    // The repository of a module can have several builds of a snapshot, with the same dependencies.
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
    includeEmptyDirs = false
    into(layout.buildDirectory.dir("test-repository"))
}

// Migrates whole projects with the published recipes. It is not part of check: it needs Java 11, 17
// and 21, Maven and the network. The recipe_consumers job of CI runs it.
tasks.register<Test>("consumerTest") {
    description = "Migrates Gradle and Maven projects, and runs their tests with TestNG 8"
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useTestNG {
        suites("src/test/resources/consumers.xml")
    }
    val repositories: FileCollection = testng8
    val repository: FileCollection = files(testRepository)
    inputs.files(repositories, repository)
    val work = temporaryDir.resolve("projects")
    val delete = serviceOf<FileSystemOperations>()
    doFirst { delete.delete { delete(work) } }
    // The builds download dependencies, so the result can change without a new input.
    outputs.upToDateWhen { false }
    outputs.cacheIf { false }
    val properties = mapOf(
        "version" to project.version.toString(),
        "root" to rootDir.path,
        "work" to work.path,
        "cliJCommander" to cliJCommanderVersion.get(),
    )
    val homes = listOf(11, 17, 21).associateWith { version ->
        javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(version) }
            .map { it.metadata.installationPath.asFile.path }
    }
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        properties.map { (name, value) -> "-Dtestng.rewrite.$name=$value" } +
            homes.map { (version, home) -> "-Dtestng.rewrite.java$version=${home.get()}" } +
            listOf(
                "-Dtestng.rewrite.testng8=${repository.singleFile}",
                "-Dtestng.rewrite.repositories=${repositories.joinToString(File.pathSeparator)}",
            )
    })
}

tasks.test {
    (testFramework.options as TestNGOptions).suites("src/test/resources/testng.xml")
    // OpenRewrite cannot parse Java files on a version of Java later than 25.
    if ((buildParameters.testJdk?.version ?: 0) > 25) {
        buildParameters.buildJdk?.let {
            javaLauncher = javaToolchains.launcherFor(it)
        }
    }
    // OpenRewrite keys Singleton preconditions by identity hash code, so -XX:hashCode=2 collides.
    jvmArgs = jvmArgs.filterNot { it.startsWith("-XX:hashCode=") }
    // The samples are data, and their TestNG is not the one that runs these tests.
    val classpath: FileCollection = testng7
    inputs.files(classpath).withPropertyName("testng7").withNormalizer(ClasspathNormalizer::class.java)
    val repository: FileCollection = files(testRepository)
    inputs.files(repository).withPropertyName("testng8").withPathSensitivity(PathSensitivity.RELATIVE)
    val version = project.version.toString()
    inputs.property("testngVersion", version)
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        listOf(
            "-Dtestng.rewrite.testng7=${classpath.joinToString(File.pathSeparator)}",
            "-Dtestng.rewrite.testng8=${repository.singleFile}",
            "-Dtestng.rewrite.version=$version",
        )
    })
}
