plugins {
    id("testng.published-java-library")
    id("testng.merge-feature-jars")
    id("testng.api-compatibility")
}

description = "Testing framework for Java"

// Compile these consumers against the released API, then run their bytecode with the merged jar.
// The same release japicmp compares the published jar with (testng.api-compatibility).
val compatibilityTest = sourceSets.create("compatibilityTest") {
    // Gradle 9 resolves this module's own coordinates as a self-dependency, regardless of version.
    compileClasspath = rootProject.configurations.detachedConfiguration(
        rootProject.dependencies.create("org.testng:testng:${buildParameters.apiBaselineVersion}"),
    ).apply { isTransitive = false }
}

dependencies {
    testImplementation(compatibilityTest.output)
    testRuntimeOnly("org.yaml:snakeyaml:2.6")
}

java {
    // The features would be merged into testng.jar as follows:
    // org.testng dependencies would be included to the jar
    // third-party dependencies would be left as regular dependencies
    optionalFeatures {
        shadedDependenciesFilter.set {
            it.owner.let { id ->
                (id is ProjectComponentIdentifier && id.build.buildPath == ":") ||
                    // The assertions ship inside testng.jar, as in 7.12.0 (#3771). Next to it,
                    // both jars would hold org.testng and org.testng.internal. On the module path,
                    // the JPMS rejects that as a split package. AssertJ, the only dependency of
                    // testng-asserts, stays a regular dependency.
                    (id is ModuleComponentIdentifier && id.group == "org.testng" && id.module == "testng-asserts")
            }
        }

        create("guice") {
            api(platform("com.google.inject:guice-bom:7.0.0"))
            api("com.google.inject:guice")
        }
        // The module is part of the feature, not just its dependency: its classes are shaded into
        // testng.jar like any other TestNG module, while snakeyaml stays an optional dependency of
        // the published pom.
        create("yaml") {
            implementation(projects.testngYaml)
        }
    }
}

dependencies {
    // Note: it is enough to mention key projects here, and testng transitives
    // would be selected automatically
    shadedDependencyElements("org.testng:testng-asserts:1.0.1")
    shadedDependencyElements(projects.testngCore)
    shadedDependencyElements(projects.testngReporters)
    // Brings testng-cli as well, so that `java -cp testng.jar org.testng.TestNG` keeps working
    shadedDependencyElements(projects.testngJcommander)
}

tasks.mergedJar {
    // testng-asserts brings its Maven descriptor; left in, it would name this jar testng-asserts
    // to the tools that read META-INF/maven.
    exclude("META-INF/maven/**")
    // No two modules declare the same service today; this future-proofs the merge if they ever do
    mergeServiceFiles()
    manifest {
        // providers.gradleProperty does not work
        // see https://github.com/gradle/gradle/issues/14972
        val name = rootProject.property("project.name").toString()
        val vendor = rootProject.property("project.vendor.name").toString()
        attributes(
            // Java 9 module name
            "Automatic-Module-Name" to project.group,

            // BND Plugin instructions (for OSGi)
            "Bundle-ManifestVersion" to 2,
            "Bundle-Name" to name,
            "Bundle-SymbolicName" to project.group,
            "Bundle-Vendor" to vendor,
            // See http://docs.osgi.org/specification/osgi.core/7.0.0/framework.module.html#i2654895
            "Bundle-License" to "Apache-2.0",
            "Bundle-Description" to project.description.orEmpty(),
            "Bundle-Version" to project.version.toString().removeSuffix("-SNAPSHOT"),
            //TestNG loads classes "by name" from configuration files, this allows to load such classes without need to know the exact package name
            "DynamicImport-Package" to "*",
            // The assertions (org.testng.Assert, org.testng.asserts, ...) are part of this jar,
            // as in 7.12.0 (#3771), so this bundle serves them on its own. They also ship in the
            // org.testng.asserts bundle. It exports its halves of org.testng and
            // org.testng.internal under the mandatory attribute split=asserts. This bundle
            // requires it with visibility:=reexport. When it is installed, the framework searches
            // it before this bundle's own content. Every consumer then sees one org.testng.Assert,
            // whether it imports org.testng, requires org.testng or uses testng-asserts alone
            // (#3643). Refresh this bundle after installing it. The requirement is optional, so a
            // runtime with no testng-asserts falls back to the copy here.
            "Require-Bundle" to "org.testng.asserts;bundle-version=\"[1.0.1,2)\";visibility:=reexport;resolution:=optional",
            "Import-Package" to """
                com.beust.jcommander;version="2.0",
                org.slf4j;version="2.0",
                org.assertj.core.api;version="[3.27,4)";resolution:=optional,
                com.google.inject;version="1.4";resolution:=optional,
                org.yaml.snakeyaml;version="2.0";resolution:=optional,
                org.yaml.snakeyaml.nodes;version="2.0";resolution:=optional,
                org.yaml.snakeyaml.constructor;version="2.0";resolution:=optional
            """.trimIndent().replace("\n", ""),
            "Export-Package" to """
                org.testng
                org.testng.annotations
                org.testng.asserts
                org.testng.cli
                org.testng.cli.jcommander
                org.testng.collections
                org.testng.internal
                org.testng.internal.annotations
                org.testng.internal.collections
                org.testng.internal.invokers
                org.testng.internal.invokers.objects
                org.testng.internal.objects
                org.testng.internal.objects.pojo
                org.testng.internal.reflect
                org.testng.internal.thread
                org.testng.internal.thread.graph
                org.testng.log
                org.testng.log4testng
                org.testng.reporters
                org.testng.reporters.jq
                org.testng.reporters.util
                org.testng.thread
                org.testng.util
                org.testng.xml
                org.testng.xml.internal
            """.trimIndent().replace("\n", ",")
        )
    }
}

// The published pom is assembled from feature variants and a shaded jar, so a wiring mistake
// silently changes what consumers resolve. Pin the expected set rather than re-checking by hand.
// Versions are ignored on purpose: dependency bumps should not require touching this list.
val verifyPublishedPomDependencies = tasks.register("verifyPublishedPomDependencies") {
    description = "Verifies the published pom declares exactly the expected dependencies"
    group = LifecycleBasePlugin.VERIFICATION_GROUP

    val pomFile = tasks.named<GenerateMavenPom>("generatePomFileForMavenPublication")
        .map { it.destination }
    inputs.file(pomFile)

    val expected = listOf(
        "com.google.inject:guice scope=compile optional=true",
        "org.assertj:assertj-core scope=compile optional=false",
        "org.jcommander:jcommander scope=compile optional=false",
        "org.jspecify:jspecify scope=compile optional=false",
        "org.slf4j:slf4j-api scope=compile optional=false",
        "org.yaml:snakeyaml scope=runtime optional=true",
    ).sorted()

    doLast {
        val pom = groovy.xml.XmlParser().parse(pomFile.get())
        // Only the project-level <dependencies>, not the ones under <dependencyManagement>
        val dependencies = (pom.get("dependencies") as groovy.util.NodeList)
            .filterIsInstance<groovy.util.Node>()
            .flatMap { (it.get("dependency") as groovy.util.NodeList).filterIsInstance<groovy.util.Node>() }

        fun groovy.util.Node.childText(tag: String): String? =
            (get(tag) as groovy.util.NodeList).filterIsInstance<groovy.util.Node>()
                .firstOrNull()?.text()?.trim()

        val actual = dependencies.map {
            "${it.childText("groupId")}:${it.childText("artifactId")}" +
                " scope=${it.childText("scope") ?: "compile"}" +
                " optional=${it.childText("optional") ?: "false"}"
        }.sorted()

        if (actual != expected) {
            throw GradleException(
                "Published pom dependencies changed.\n" +
                    "Expected:\n  ${expected.joinToString("\n  ")}\n" +
                    "Actual:\n  ${actual.joinToString("\n  ")}\n" +
                    "Update the expected list in testng-build.gradle.kts if this is intended."
            )
        }
    }
}

tasks.check {
    dependsOn(verifyPublishedPomDependencies)
}

// ModulePathConsumerTest puts exactly what a build resolves for org.testng:testng on the module
// path: the published jar and its runtime dependencies (#3771).
tasks.test {
    val modulePath = configurations.runtimeClasspath.map { it.files }
    inputs.files(modulePath).withPropertyName("modulePath").withNormalizer(ClasspathNormalizer::class.java)
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        listOf("-Dtestng.modulePath=${modulePath.get().joinToString(File.pathSeparator)}")
    })
}

// The samples are classes that a test runs, and some fail on purpose.
tasks.test {
    exclude("**/samples/**")
}

// PublishedBytecodeTest checks the class files of the published jar against it (#3652).
tasks.test {
    systemProperty("testng.targetJavaVersion", buildParameters.targetJavaVersion)
}

// ReadmeJavaVersionTest compares the two files.
tasks.test {
    inputs.files(rootProject.files("README.md", "gradle.properties"))
        .withPropertyName("documentedJavaVersion")
        .withPathSensitivity(PathSensitivity.RELATIVE)
}

// testng-asserts is shaded from Maven, not from a project of this build, so it has no
// source-folders variant: mergedSourcesJar and mergedJavadoc would leave the assertion classes
// out. Its published sources jar fills that gap (#3771).
val testngAssertsSources = configurations.create("testngAssertsSources") {
    description = "Resolves the sources jar of the testng-asserts version shaded into testng.jar"
    isCanBeConsumed = false
    isCanBeResolved = true
    isTransitive = false
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.DOCUMENTATION))
        attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL))
        attribute(DocsType.DOCS_TYPE_ATTRIBUTE, objects.named(DocsType.SOURCES))
    }
}

// The version is the one mergedJar shades, read from the same resolution, so the sources and
// javadoc jars cannot drift from the classes when a declaration of testng-asserts changes.
testngAssertsSources.withDependencies {
    val shaded = configurations["shadedDependencyFullRuntimeClasspath"].incoming.resolutionResult
        .allComponents
        .map { it.id }
        .filterIsInstance<ModuleComponentIdentifier>()
        .single { it.group == "org.testng" && it.module == "testng-asserts" }
    add(project.dependencies.create("org.testng:testng-asserts:${shaded.version}"))
}

val unpackTestngAssertsSources = tasks.register<Sync>("unpackTestngAssertsSources") {
    description = "Unpacks the testng-asserts sources for the merged sources and javadoc jars"
    from(testngAssertsSources.elements.map { files -> files.map { zipTree(it.asFile) } })
    include("**/*.java")
    into(layout.buildDirectory.dir("testng-asserts-sources"))
}

tasks.named<Jar>("mergedSourcesJar") {
    from(unpackTestngAssertsSources)
}

tasks.named<Javadoc>("mergedJavadoc") {
    source(unpackTestngAssertsSources)
}
