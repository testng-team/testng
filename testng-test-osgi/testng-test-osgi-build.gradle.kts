plugins {
    id("testng.java-library")
}

// This module tests the published bundle. Its classes are tests, so the audit skips them.
pluginManager.withPlugin("io.github.andygoossens.modernizer") {
    configure<io.github.andygoossens.gradle.plugins.ModernizerPluginExtension> {
        skip.set(true)
    }
}

// <editor-fold defaultstate="collapsed" desc="Consumer bundles written against the released TestNG">
// An existing OSGi consumer is compiled against the release it was written for, and must keep
// resolving against this build with its manifest unchanged (#3643). Same baseline as japicmp.
val osgiConsumer = sourceSets.create("osgiConsumer") {
    compileClasspath = rootProject.configurations.detachedConfiguration(
        rootProject.dependencies.create("org.testng:testng:${buildParameters.apiBaselineVersion}"),
    ).apply { isTransitive = false } + rootProject.configurations.detachedConfiguration(
        // GuiceConsumer uses the Guice version that TestNG builds with, not that of the baseline.
        rootProject.dependencies.create("com.google.inject:guice:7.0.0"),
    )
}

// A consumer that moved to testng-asserts 2, where Assert is in org.testng.asserts (#3456).
val asserts2 = configurations.create("asserts2") {
    description = "The testng-asserts 2 bundle, for Asserts2ConsumerTest"
    isCanBeConsumed = false
    isCanBeResolved = true
    isTransitive = false
}
val osgiConsumerAsserts2 = sourceSets.create("osgiConsumerAsserts2") {
    compileClasspath = asserts2 + configurations.testCompileClasspath.get()
}

// The two manifest styles a consumer of 7.12.0 may have. 7.12.0 exported its packages without a
// version, so a bnd-generated import carries no range either. No DynamicImport-Package: the
// manifest alone has to make org.testng.Assert reachable.
fun consumerBundle(
    taskName: String,
    symbolicName: String,
    wiring: Pair<String, String>,
    classes: SourceSet = osgiConsumer,
) =
    tasks.register<Jar>(taskName) {
        description = "Packages the ${classes.name} classes as the $symbolicName bundle"
        archiveBaseName.set(symbolicName)
        destinationDirectory.set(layout.buildDirectory.dir("osgi-consumers"))
        from(classes.output)
        manifest {
            attributes(
                "Bundle-ManifestVersion" to "2",
                "Bundle-SymbolicName" to symbolicName,
                "Bundle-Version" to "1.0.0",
                wiring,
            )
        }
    }

val importPackageConsumerJar = consumerBundle(
    "importPackageConsumerJar",
    "testng.osgi.consumer.importpackage",
    "Import-Package" to "org.testng,org.testng.annotations,org.testng.asserts",
)
val requireBundleConsumerJar = consumerBundle(
    "requireBundleConsumerJar",
    "testng.osgi.consumer.requirebundle",
    "Require-Bundle" to "org.testng",
)
// Uses testng-asserts on its own: the mandatory attribute is how a bundle reaches the assertion
// half of org.testng without the TestNG bundle. Only AssertionsOnlyConsumer may be loaded from it.
val standaloneConsumerJar = consumerBundle(
    "standaloneConsumerJar",
    "testng.osgi.consumer.standalone",
    "Import-Package" to "org.testng;split=asserts,org.testng.asserts",
)
val asserts2ImportPackageConsumerJar = consumerBundle(
    "asserts2ImportPackageConsumerJar",
    "testng.osgi.consumer.asserts2.importpackage",
    "Import-Package" to "org.testng,org.testng.annotations,org.testng.asserts",
    osgiConsumerAsserts2,
)
val asserts2RequireBundleConsumerJar = consumerBundle(
    "asserts2RequireBundleConsumerJar",
    "testng.osgi.consumer.asserts2.requirebundle",
    "Require-Bundle" to "org.testng",
    osgiConsumerAsserts2,
)
val guiceConsumerJar = consumerBundle(
    "guiceConsumerJar",
    "testng.osgi.consumer.guice",
    "Import-Package" to
        "org.testng,org.testng.annotations,com.google.inject,com.google.inject.binder,jakarta.inject",
)
// </editor-fold>

val testngRepository = configurations.create("testngRepository") {
    isCanBeConsumed = false
    isCanBeResolved = true
    description =
        "Consumes local maven repository directory that contains the artifacts produced by :testng"
    attributes {
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named("maven-repository"))
        attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL))
    }
}

dependencies {
    asserts2(libs.testng.asserts2)
    testngRepository(projects.testng)
    testngRepository(projects.testngCli)
    testngRepository(projects.testngYaml)

    testImplementation(projects.testng) {
        capabilities {
            requireFeature("guice")
        }
    }

    testImplementation(projects.testngCli)
    testImplementation(projects.testngYaml)

    testRuntimeOnly(projects.testngScript)
    // The script engine of ScriptFragmentTest. TestNG finds it through the context class loader.
    testRuntimeOnly("org.apache-extras.beanshell:bsh:2.0b6")

    // testng.jar has no assertion classes and does not depend on testng-asserts (#3197). The tests
    // install that bundle next to it, or on its own, as a consumer may.
    testRuntimeOnly(libs.testng.asserts)
    testRuntimeOnly("org.opentest4j:opentest4j:1.3.0") {
        because("The testng-asserts 2 bundle imports org.opentest4j")
    }
    testImplementation("javax:javaee-api:8.0.1") {
        // The dependency was not obvious, logged https://github.com/cbeust/testng/issues/2578
        because("PaxExam uses javax.transaction.NotSupportedException and other classes")
    }
    testImplementation("org.ops4j.pax.exam:pax-exam-container-native:4.14.0")
    // pax-exam is not yet compatible with junit5
    // see https://github.com/ops4j/org.ops4j.pax.exam2/issues/886
    testImplementation("org.ops4j.pax.exam:pax-exam-testng:4.14.0")
    testImplementation("org.ops4j.pax.exam:pax-exam-link-mvn:4.14.0")
    testImplementation("org.ops4j.pax.url:pax-url-aether:3.0.3")
    testImplementation("org.apache.felix:org.apache.felix.framework:7.0.5")
    testRuntimeOnly("org.apache.servicemix.bundles:org.apache.servicemix.bundles.aopalliance:1.0_6") {
        because("Guice requires org.aopalliance.intercept package in osgi, however, aopalliance:aopalliance has no osgi headers")
    }
    testRuntimeOnly("com.google.errorprone:error_prone_annotations:2.50.0") {
        because("It is needed for Guava, only recent version of error_prone_annotations have osgi headers")
    }
    testRuntimeOnly("org.ops4j.pax.logging:pax-logging-api:2.3.4") {
        because("It will actually be used in osgi for logging")
    }
    testRuntimeOnly("org.ops4j.pax.logging:pax-logging-logback:2.3.4") {
        because("It will actually be used in osgi for logging, basic slf4j+logback is hard to launch in osgi, see https://stackoverflow.com/a/77867804")
    }
    testRuntimeOnly("org.apache.aries.spifly:org.apache.aries.spifly.dynamic.framework.extension:1.3.7") {
        because("slf4j-api 2.0 requires osgi.serviceloader.processor, see https://stackoverflow.com/a/77867804")
    }
}

// <editor-fold defaultstate="collapsed" desc="Pass dependency versions to pax-exam container">
val depDir = layout.buildDirectory.dir("pax-dependencies")

val generateDependenciesProperties = tasks.register<WriteProperties>("generateDependenciesProperties") {
    description = "Generates dependencies.properties so pax-exam can use .versionAsInProject()"
    destinationFile.set(depDir.map { it.file("META-INF/maven/dependencies.properties") })
    property("groupId", project.group)
    property("artifactId", project.name)
    property("version", project.version)
    property("${project.group}/${project.name}/version", "${project.version}")
    dependsOn(configurations.testRuntimeClasspath)
    dependsOn(testngRepository)
    // The versions are added in doFirst, so Gradle does not see them. Without this input, the build
    // cache returns the file of an older build, and pax-exam installs the versions of that build.
    inputs.property(
        "resolvedVersions",
        configurations.testRuntimeClasspath.flatMap { it.incoming.artifacts.resolvedArtifacts }
            .map { artifacts -> artifacts.map { it.id.componentIdentifier.displayName }.sorted() },
    )
    doFirst {
        configurations.testRuntimeClasspath.get().resolvedConfiguration.resolvedArtifacts.forEach {
            val prefix = "${it.moduleVersion.id.group}/${it.moduleVersion.id.name}"
            property("$prefix/scope", "compile")
            property("$prefix/type", it.extension.orEmpty())
            property("$prefix/version", it.moduleVersion.id.version)
        }
    }
}

sourceSets.test {
    output.dir(mapOf("builtBy" to generateDependenciesProperties), depDir)
}
// </editor-fold>

// This repository is used instead of ~/.m2/... to avoid clash with /.m2/ contents
val paxLocalCacheRepository = layout.buildDirectory.dir("pax-repo")

val cleanCachedTestng = tasks.register<Delete>("cleanCachedTestng") {
    description =
        "Removes cached testng.jar from pax-repo folder so pax-exam always resolves the recent one"
    delete(paxLocalCacheRepository.map { it.dir("org/testng") })
}

// Shared by both test tasks: where the consumer bundles and the bundles under test are.
tasks.withType<Test>().configureEach {
    val importPackageConsumer = importPackageConsumerJar.flatMap { it.archiveFile }
    val requireBundleConsumer = requireBundleConsumerJar.flatMap { it.archiveFile }
    val standaloneConsumer = standaloneConsumerJar.flatMap { it.archiveFile }
    val guiceConsumer = guiceConsumerJar.flatMap { it.archiveFile }
    val asserts2ImportPackageConsumer = asserts2ImportPackageConsumerJar.flatMap { it.archiveFile }
    val asserts2RequireBundleConsumer = asserts2RequireBundleConsumerJar.flatMap { it.archiveFile }
    val asserts2Bundle: FileCollection = asserts2
    inputs.file(asserts2ImportPackageConsumer).withPropertyName("asserts2ImportPackageConsumer")
    inputs.file(asserts2RequireBundleConsumer).withPropertyName("asserts2RequireBundleConsumer")
    inputs.files(asserts2Bundle).withPropertyName("asserts2Bundle")
    inputs.file(guiceConsumer).withPropertyName("guiceConsumer")
    inputs.file(standaloneConsumer).withPropertyName("standaloneConsumer")
    inputs.file(importPackageConsumer).withPropertyName("importPackageConsumer")
    inputs.file(requireBundleConsumer).withPropertyName("requireBundleConsumer")
    // The embedded tests start a framework of their own and install these bundles from their
    // files, choosing which ones each scenario gets.
    val frameworkBundles = setOf(
        "org.testng:testng", "org.testng:testng-cli", "org.testng:testng-script", "org.testng:testng-yaml",
        "org.testng:testng-asserts", "org.jcommander:jcommander", "org.yaml:snakeyaml",
        "org.assertj:assertj-core", "net.bytebuddy:byte-buddy",
        "org.opentest4j:opentest4j",
        "com.google.inject:guice", "jakarta.inject:jakarta.inject-api", "com.google.guava:guava",
        "com.google.guava:failureaccess",
        "org.apache.servicemix.bundles:org.apache.servicemix.bundles.aopalliance",
    )
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        configurations.testRuntimeClasspath.get().resolvedConfiguration.resolvedArtifacts
            .filter { "${it.moduleVersion.id.group}:${it.name}" in frameworkBundles && it.classifier == null }
            .map { "-Dtestng.osgi.bundle.${it.moduleVersion.id.group}:${it.name}=${it.file.absolutePath}" }
    })
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        listOf(
            "-Dtestng.osgi.consumer.guiceJar=${guiceConsumer.get().asFile.absolutePath}",
            "-Dtestng.osgi.consumer.standaloneJar=${standaloneConsumer.get().asFile.absolutePath}",
            "-Dtestng.osgi.consumer.importPackageJar=${importPackageConsumer.get().asFile.absolutePath}",
            "-Dtestng.osgi.consumer.requireBundleJar=${requireBundleConsumer.get().asFile.absolutePath}",
            "-Dtestng.osgi.consumer.asserts2ImportPackageJar=${asserts2ImportPackageConsumer.get().asFile.absolutePath}",
            "-Dtestng.osgi.consumer.asserts2RequireBundleJar=${asserts2RequireBundleConsumer.get().asFile.absolutePath}",
            "-Dtestng.osgi.asserts2Bundle=${asserts2Bundle.singleFile.absolutePath}",
        )
    })
}

// The tests under embedded/ start an OSGi framework of their own and run once per framework
// implementation: the split-package wiring #3643 relies on is resolver behaviour, and Felix and
// Equinox each have their own resolver. They cannot share a task with the pax-exam ones:
// @Listeners(PaxExam.class) on one class registers the listener for the whole TestNG run.
val embeddedFrameworkClasses = "org/testng/test/osgi/embedded/**"
val felixFramework = "org.apache.felix:org.apache.felix.framework"

val equinoxFramework = configurations.create("equinoxFramework") {
    isCanBeConsumed = false
    isCanBeResolved = true
    isTransitive = false
    description = "The Equinox framework the embedded OSGi tests run on instead of Felix"
}

dependencies {
    equinoxFramework("org.eclipse.platform:org.eclipse.osgi:3.25.0")
}

fun embeddedFrameworkTest(
    name: String,
    framework: String,
    symbolicName: String,
    frameworkClasspath: () -> FileCollection,
) =
    tasks.register<Test>(name) {
        description = "Runs the OSGi tests that start their own framework, on $framework"
        group = LifecycleBasePlugin.VERIFICATION_GROUP
        testClassesDirs = sourceSets.test.get().output.classesDirs
        classpath = frameworkClasspath()
        useTestNG()
        include(embeddedFrameworkClasses)
        systemProperty("testng.osgi.framework", symbolicName)
    }

val embeddedFelixTest = embeddedFrameworkTest("embeddedFelixTest", "Felix", "org.apache.felix.framework") {
    sourceSets.test.get().runtimeClasspath
}

val embeddedEquinoxTest = embeddedFrameworkTest("embeddedEquinoxTest", "Equinox", "org.eclipse.osgi") {
    // Felix is on the test classpath for pax-exam. Swap it for Equinox, so the FrameworkFactory
    // the tests look up is Equinox's.
    val felixJars = configurations.testRuntimeClasspath.get().incoming.artifactView {
        componentFilter {
            it is ModuleComponentIdentifier && "${it.group}:${it.module}" == felixFramework
        }
    }.files
    sourceSets.test.get().runtimeClasspath - felixJars + equinoxFramework
}

tasks.check {
    dependsOn(embeddedFelixTest, embeddedEquinoxTest)
}

tasks.test {
    exclude(embeddedFrameworkClasses)
    dependsOn(generateDependenciesProperties)
    dependsOn(cleanCachedTestng)
    dependsOn(testngRepository)
    systemProperty("logback.configurationFile", file("src/test/resources/logback-test.xml"))
    // Regular systemProperty can't be used here as we need lazy evaluation of testngRepository
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        listOf(
            "-Dtestng.org.ops4j.pax.url.mvn.repositories=" +
                    testngRepository.files.withIndex().joinToString("") { (index, repository) ->
                        "file:${repository.absolutePath}@snapshots@id=testng-current-$index,"
                    } +
                    "${project.findProperty("osgi.test.mavencentral.url")}@id=central",
            "-Dtestng.org.ops4j.pax.url.mvn.localRepository=file:${paxLocalCacheRepository.get().asFile.absolutePath}@id=pax-repo"
        )
    })
}
