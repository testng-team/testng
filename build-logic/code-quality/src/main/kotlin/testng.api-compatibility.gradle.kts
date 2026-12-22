import buildlogic.configureApiCompatibilityGate
import buildlogic.exportedPackages
import me.champeau.gradle.japicmp.JapicmpTask
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier

plugins {
    id("me.champeau.gradle.japicmp")
    id("build-logic.build-params")
}

// Binary and source compatibility of the published jar against the last release. What the gate
// checks lives in buildlogic/ApiCompatibility.kt; this file only says which jars it compares.
//
// Applied to :testng only: the jar consumers get is mergedJar, so that
// is what is compared, not the per-module jars it is merged from.
//
// Blocking by default: any incompatibility left unexcluded fails the task.
// -PfailOnApiCompatibility=false only reports; -PskipApiCompatibility=true skips the task.

val baselineVersion = buildParameters.apiBaselineVersion
val blocking = buildParameters.failOnApiCompatibility
val skip = buildParameters.skipApiCompatibility

// Gradle 9 resolves this module's own coordinates as a self-dependency, regardless of version,
// so the baseline is resolved from the root project (as compatibilityTest does).
fun baseline(feature: String? = null) =
    (rootProject.dependencies.create("org.testng:testng:$baselineVersion") as ModuleDependency).apply {
        if (feature != null) {
            capabilities { requireCapability("org.testng:testng-$feature") }
        }
    }

fun Configuration.javaRuntimeLibrary() = attributes {
    attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
    attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
    attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
    attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL))
}

val baselineJar = rootProject.configurations.detachedConfiguration(baseline()).apply {
    isTransitive = false
    javaRuntimeLibrary()
}

// What a consumer of the baseline sees, optional features included: the release's pom marks guice
// and snakeyaml optional, so they would not come in transitively, and without them japicmp cannot
// load the classes that use them. Its Gradle module metadata declares them as the testng-guice and
// testng-yaml capabilities, at the versions that release was built with.
val baselineClasspath = rootProject.configurations.detachedConfiguration(
    baseline(),
    baseline("guice"),
    baseline("yaml"),
).apply { javaRuntimeLibrary() }

// The third-party dependencies of the merged jar, optional features included: the same resolution
// mergedJar starts from, with the TestNG modules it shades left out.
val currentClasspath = configurations.named("shadedDependencyFullRuntimeClasspath")

// Every module mergedJar shades is left out: its classes are compared in the merged jar itself.
// mergedJars resolves that set, from the same shadedDependenciesFilter that decides what mergedJar
// shades, so no second rule is kept here.
val shadedModules = configurations.named("mergedJars").map { merged ->
    merged.incoming.resolutionResult.allComponents
        .map { it.id }
        .filterIsInstance<ModuleComponentIdentifier>()
        .map { it.moduleIdentifier }
        .toSet()
}

val externalDependencies = currentClasspath.map { classpath ->
    classpath.incoming.artifactView {
        componentFilter { it is ModuleComponentIdentifier && it.moduleIdentifier !in shadedModules.get() }
    }.files
}

// A consumer that uses the assertions adds testng-asserts next to the merged jar (#3197). This is
// the version that the tests use.
val assertionsClasspath = rootProject.configurations.detachedConfiguration(
    rootProject.dependencies.create("org.testng:testng-asserts:1.0.1"),
).apply { javaRuntimeLibrary() }

val assertionsJar = assertionsClasspath.incoming.artifactView {
    componentFilter { it is ModuleComponentIdentifier && it.module == "testng-asserts" }
}.files

// The command line classes are in org.testng:testng-cli, not in the merged jar (#2736).
val cliClasspath = configurations.create("apiCompatibilityCli") {
    description = "Resolves testng-cli and its dependencies, to compare it with the baseline"
    isCanBeConsumed = false
    isCanBeResolved = true
    javaRuntimeLibrary()
    dependencies.add(project.dependencies.project(mapOf("path" to ":testng-cli")))
}

val cliJar = cliClasspath.incoming.artifactView {
    componentFilter { it is ProjectComponentIdentifier && it.projectPath == ":testng-cli" }
}.files

val cliDependencies = cliClasspath.incoming.artifactView {
    componentFilter { it is ModuleComponentIdentifier }
}.files

val mergedJarFile = tasks.named<Jar>("mergedJar").flatMap { it.archiveFile }

val japicmp = tasks.register<JapicmpTask>("japicmp") {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    description = "Compares the published jar's API with TestNG $baselineVersion"

    // Each jar is on its own classpath as well (baselineClasspath resolves the release jar too):
    // japicmp resolves a compared class's superclass and interfaces through the classpath, not
    // through the archive (7.12.0's AssertJUnit extends org.testng.internal.junit.ArrayAsserts).
    oldArchives.from(baselineJar)
    oldClasspath.from(baselineClasspath)
    // The assertion classes (org.testng.Assert, AssertJUnit, FileAssert, org.testng.asserts,
    // org.testng.internal.junit, EclipseInterface) are in org.testng:testng-asserts and not in the
    // merged jar (#3197). The baseline jar holds them, so the two jars are compared with it
    // together. testng-cli is compared the same way (#2736). The report therefore does not show that
    // the classes changed jar.
    newArchives.from(mergedJarFile, assertionsJar, cliJar)
    newClasspath.from(mergedJarFile, externalDependencies, assertionsClasspath, cliJar, cliDependencies)

    // Every class of these jars is compared, internal and non-exported packages included, so a
    // package nobody exports is not skipped silently. The summary flags the rows whose package
    // either side exports through OSGi (the union, so a package one side stopped exporting still
    // shows).
    val oldPackages = baselineJar.elements.map { jars -> jars.flatMap { exportedPackages(it.asFile) } }
    val newPackages = mergedJarFile.map { exportedPackages(it.asFile) }
    configureApiCompatibilityGate(
        blocking = blocking,
        packages = provider { emptyList() },
        reportDirectory = layout.buildDirectory.dir("reports/japicmp"),
        osgiExportedPackages = oldPackages.zip(newPackages) { old, new -> (old + new).distinct().sorted() },
    )

    // The breaks that are accepted for this baseline. Accept one here, with a comment that names its
    // PR: one methodExcludes or fieldExcludes entry per member, never a package or a change type,
    // so anything else still fails the check. For a change on a class itself, pass its change type
    // to the call above, as acceptedClassChanges: a classExcludes entry would hide every later
    // break in the class. Internal packages exported through OSGi may break when the break is recorded under
    // "Possible backward incompatible changes" in CHANGELOG.md. Clear the list when the baseline
    // moves to a release that has the changes.

    // #2736: the deprecated org.testng.Converter is removed, because testng-cli must not share the
    // package org.testng with testng.jar. The whole class is gone, so this entry hides no other
    // break. org.testng.cli.jcommander.Converter replaces it.
    classExcludes.add("org.testng.Converter")

    // A local copy: the lambda would otherwise capture this script, which the configuration cache
    // cannot serialize.
    val skipped = skip
    onlyIf("skipApiCompatibility is false") { !skipped }
}

tasks.named("check") {
    dependsOn(japicmp)
}
