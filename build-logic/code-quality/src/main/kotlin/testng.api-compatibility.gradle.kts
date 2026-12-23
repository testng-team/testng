import buildlogic.AcceptedApiBreak
import buildlogic.ApiElement
import buildlogic.configureApiCompatibilityGate
import buildlogic.exportedPackages
import japicmp.model.JApiCompatibilityChangeType.CLASS_REMOVED
import japicmp.model.JApiCompatibilityChangeType.METHOD_REMOVED
import me.champeau.gradle.japicmp.JapicmpTask
import org.gradle.api.artifacts.component.ModuleComponentIdentifier

plugins {
    id("me.champeau.gradle.japicmp")
    id("build-logic.build-params")
}

// Binary and source compatibility of the published jar against the last release. What the gate
// checks lives in buildlogic/ApiCompatibility.kt; this file only says which jars it compares.
//
// Applied to :testng only, the one published module: the jar consumers get is mergedJar, so that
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

val externalDependencies = currentClasspath.map { classpath ->
    classpath.incoming.artifactView {
        componentFilter { it is ModuleComponentIdentifier }
    }.files
}

val mergedJarFile = tasks.named<Jar>("mergedJar").flatMap { it.archiveFile }

// The assertion classes moved to org.testng:testng-asserts, with the same names (#3197).
// PublishedBytecodeTest checks that they stay out of the jar.
val movedToTestngAsserts = listOf(
    "org.testng.Assert",
    "org.testng.AssertJUnit",
    "org.testng.FileAssert",
    "org.testng.asserts.Assertion",
    "org.testng.asserts.IAssert",
    "org.testng.asserts.IAssertLifecycle",
    "org.testng.asserts.LoggingAssert",
    "org.testng.asserts.SoftAssert",
    "org.testng.internal.EclipseInterface",
    "org.testng.internal.junit.ArrayAsserts",
    "org.testng.internal.junit.ArrayComparisonFailure",
    "org.testng.internal.junit.ComparisonCriteria",
    "org.testng.internal.junit.ExactComparisonCriteria",
    "org.testng.internal.junit.InexactComparisonCriteria",
).map {
    AcceptedApiBreak(it, CLASS_REMOVED, "#3953", notDeprecatedReason = "Moved to org.testng:testng-asserts")
}

val japicmp = tasks.register<JapicmpTask>("japicmp") {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    description = "Compares the published jar's API with TestNG $baselineVersion"

    // Each jar is on its own classpath as well (baselineClasspath resolves the release jar too):
    // japicmp resolves a compared class's superclass and interfaces through the classpath, not
    // through the archive (7.12.0's AssertJUnit extends org.testng.internal.junit.ArrayAsserts).
    oldArchives.from(baselineJar)
    oldClasspath.from(baselineClasspath)
    newArchives.from(mergedJarFile)
    newClasspath.from(mergedJarFile, externalDependencies)

    // Every class of both jars is compared, internal and non-exported packages included, so a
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
        // The accepted breaks from the baseline. Add one AcceptedApiBreak per member, or one
        // CLASS_REMOVED for a whole class. Do not use methodExcludes, fieldExcludes or
        // classExcludes: they hide the break from the report, and nobody notices a stale entry.
        // Internal packages exported through OSGi may break when the break is recorded under
        // "Possible backward incompatible changes" in CHANGELOG.md. Clear the list when the baseline
        // moves to a release that has the changes.
        acceptedBreaks = movedToTestngAsserts + listOf(
            AcceptedApiBreak(
                "org.testng.internal.Utils", METHOD_REMOVED, "#3954",
                ApiElement.method("writeFile", "java.lang.String", "java.lang.String", "java.lang.String"),
                notDeprecatedReason = "Internal, recorded in CHANGELOG.md. Use writeUtf8File.",
            ),
            AcceptedApiBreak(
                "org.testng.internal.Utils", METHOD_REMOVED, "#3954",
                ApiElement.method("writeResourceToFile", "java.io.File", "java.lang.String", "java.lang.Class"),
                notDeprecatedReason = "Internal, recorded in CHANGELOG.md. The file is a Path.",
            ),
            AcceptedApiBreak(
                "org.testng.internal.protocols.Processor", METHOD_REMOVED, "#3956",
                ApiElement.method(
                    "findClassesInDirPackage",
                    "java.lang.String", "java.util.List", "java.util.List", "java.lang.String", "boolean",
                ),
                notDeprecatedReason = "Internal, recorded in CHANGELOG.md. The directory is a Path.",
            ),
        ),
    )

    // A local copy: the lambda would otherwise capture this script, which the configuration cache
    // cannot serialize.
    val skipped = skip
    onlyIf("skipApiCompatibility is false") { !skipped }
}

tasks.named("check") {
    dependsOn(japicmp)
}
