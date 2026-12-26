import buildlogic.VerifyPublishedPomDependencies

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
}

java {
    // The features would be merged into testng.jar as follows:
    // org.testng dependencies would be included to the jar
    // third-party dependencies would be left as regular dependencies
    optionalFeatures {
        shadedDependenciesFilter.set {
            it.owner.let { id -> id is ProjectComponentIdentifier && id.build.buildPath == ":" }
        }

        create("guice") {
            api(platform("com.google.inject:guice-bom:7.0.0"))
            api("com.google.inject:guice")
        }
    }
}

dependencies {
    // Note: it is enough to mention key projects here, and testng transitives
    // would be selected automatically
    shadedDependencyElements(projects.testngCore)
    shadedDependencyElements(projects.testngReporters)
}

// testng.jar is the only jar that has all the packages of the org.testng module, so its descriptor is
// compiled here, against the classes of the modules that mergedJar merges.
val compileModuleInfo = tasks.register<JavaCompile>("compileModuleInfo") {
    description = "Compiles the module descriptor of testng.jar"
    val mergedModules: FileCollection = configurations.mergedJars.get()
    inputs.files(mergedModules).withPropertyName("mergedModules").withNormalizer(ClasspathNormalizer::class.java)
    source("src/main/module")
    classpath = files()
    modularity.inferModulePath.set(false)
    destinationDirectory.set(layout.buildDirectory.dir("classes/java/moduleInfo"))
    // Third-party jars only: the merged modules are patched into org.testng.
    val requiredModules = configurations.shadedDependencyFullRuntimeClasspath.get().incoming.artifactView {
        componentFilter { it is ModuleComponentIdentifier }
    }.files
    inputs.files(requiredModules).withPropertyName("requiredModules").withNormalizer(ClasspathNormalizer::class.java)
    options.javaModuleVersion.set(project.version.toString())
    options.compilerArgumentProviders.add(CommandLineArgumentProvider {
        listOf(
            "--module-path", requiredModules.asPath,
            "--patch-module", "org.testng=${mergedModules.asPath}",
        )
    })
}

tasks.mergedSourcesJar {
    from("src/main/module")
}

tasks.mergedJar {
    // Shadow leaves out module descriptors, because those of merged jars do not describe the result.
    // No merged jar has one: this is the descriptor of testng.jar itself.
    excludes.remove("module-info.class")
    from(compileModuleInfo)
    // No two modules declare the same service today; this future-proofs the merge if they ever do
    mergeServiceFiles()
    manifest {
        // providers.gradleProperty does not work
        // see https://github.com/gradle/gradle/issues/14972
        val name = rootProject.property("project.name").toString()
        val vendor = rootProject.property("project.vendor.name").toString()
        attributes(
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
            // The assertions (org.testng.Assert, org.testng.asserts, ...) are not in this jar
            // (#3197). The org.testng.asserts bundle exports its halves of org.testng and
            // org.testng.internal under the mandatory attribute split=asserts. This bundle
            // requires it with visibility:=reexport, so a consumer that imports org.testng or
            // requires org.testng sees org.testng.Assert (#3643). Refresh this bundle after
            // installing it. The requirement is optional: TestNG itself uses no assertion.
            // testng-asserts 2 has all its public classes in org.testng.asserts and needs no split.
            "Require-Bundle" to "org.testng.asserts;bundle-version=\"[1.0.1,3)\";visibility:=reexport;resolution:=optional",
            "Import-Package" to """
                org.slf4j;version="2.0",
                com.google.inject;version="1.4";resolution:=optional
            """.trimIndent().replace("\n", ""),
            "Export-Package" to """
                org.testng
                org.testng.annotations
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
val verifyPublishedPomDependencies =
    tasks.register<VerifyPublishedPomDependencies>("verifyPublishedPomDependencies") {
        pomFile.set(layout.file(
            tasks.named<GenerateMavenPom>("generatePomFileForMavenPublication").map { it.destination }
        ))
        expected.set(
            listOf(
                "com.google.inject:guice scope=compile optional=true",
                "org.jspecify:jspecify scope=compile optional=false",
                "org.slf4j:slf4j-api scope=compile optional=false",
            )
        )
    }

tasks.check {
    dependsOn(verifyPublishedPomDependencies)
}

val assertionsPath = configurations.create("assertionsPath") {
    description = "testng-asserts and its dependencies, for ClassPathConsumerTest"
    isCanBeConsumed = false
    isCanBeResolved = true
}

val assertions2Path = configurations.create("assertions2Path") {
    description = "testng-asserts 2 and its dependencies, for ModulePathConsumerTest"
    isCanBeConsumed = false
    isCanBeResolved = true
}

val cliPath = configurations.create("cliPath") {
    description = "What a consumer resolves for org.testng:testng-cli, org.testng:testng included"
    isCanBeConsumed = false
    isCanBeResolved = true
}

val guicePath = configurations.create("guicePath") {
    description = "Guice and its dependencies, for ModuleDescriptorTest"
    isCanBeConsumed = false
    isCanBeResolved = true
}

val yamlPath = configurations.create("yamlPath") {
    description = "What a consumer resolves for org.testng:testng-yaml, org.testng:testng included"
    isCanBeConsumed = false
    isCanBeResolved = true
}

val scriptPath = configurations.create("scriptPath") {
    description = "What a consumer resolves for testng-cli, testng-script and a script engine"
    isCanBeConsumed = false
    isCanBeResolved = true
}

dependencies {
    assertionsPath(libs.testng.asserts)
    assertions2Path(libs.testng.asserts2)
    cliPath(projects.testngCli)
    guicePath(platform("com.google.inject:guice-bom:7.0.0"))
    guicePath("com.google.inject:guice")
    scriptPath(projects.testngCli)
    scriptPath(projects.testngScript)
    scriptPath("org.apache-extras.beanshell:bsh:2.0b6")
    yamlPath(projects.testngYaml)
}

// ClassPathConsumerTest adds testng-asserts to the class path, as a consumer does (#3197).
tasks.test {
    val assertions = assertionsPath.incoming.files
    inputs.files(assertions).withPropertyName("assertionsPath").withNormalizer(ClasspathNormalizer::class.java)
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        listOf("-Dtestng.assertionsPath=${assertions.joinToString(File.pathSeparator)}")
    })
}

// ModulePathConsumerTest uses the assertions of testng-asserts 2 in a named module (#3456).
tasks.test {
    val assertions2: FileCollection = assertions2Path
    inputs.files(assertions2).withPropertyName("assertions2Path").withNormalizer(ClasspathNormalizer::class.java)
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        listOf("-Dtestng.assertions2Path=${assertions2.joinToString(File.pathSeparator)}")
    })
}

// The consumer tests add testng-yaml to the class path and to the module path (#2736).
tasks.test {
    val yaml = yamlPath.incoming.files
    inputs.files(yaml).withPropertyName("yamlPath").withNormalizer(ClasspathNormalizer::class.java)
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        listOf("-Dtestng.yamlPath=${yaml.joinToString(File.pathSeparator)}")
    })
}

// The consumer tests for the class path, the module path and the command line use
// exactly what a build resolves for org.testng:testng-cli: that jar, the published testng.jar and
// their runtime dependencies (#3771).
tasks.test {
    val modulePath: FileCollection = cliPath
    inputs.files(modulePath).withPropertyName("modulePath").withNormalizer(ClasspathNormalizer::class.java)
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        listOf("-Dtestng.modulePath=${modulePath.joinToString(File.pathSeparator)}")
    })
}

// ModuleDescriptorTest gives Guice to jdeps and to a module that uses it (#3456).
tasks.test {
    val guice: FileCollection = guicePath
    inputs.files(guice).withPropertyName("guicePath").withNormalizer(ClasspathNormalizer::class.java)
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        listOf("-Dtestng.guicePath=${guice.joinToString(File.pathSeparator)}")
    })
}

// ModulePathConsumerTest also selects methods with a script (#3746).
tasks.test {
    val modulePath: FileCollection = scriptPath
    inputs.files(modulePath).withPropertyName("scriptModulePath").withNormalizer(ClasspathNormalizer::class.java)
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        listOf("-Dtestng.scriptModulePath=${modulePath.joinToString(File.pathSeparator)}")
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
