import buildlogic.AcceptedApiBreak
import buildlogic.ApiElement
import buildlogic.configureApiCompatibilityGate
import buildlogic.exportedPackages
import japicmp.model.JApiCompatibilityChangeType.CLASS_REMOVED
import japicmp.model.JApiCompatibilityChangeType.CONSTRUCTOR_REMOVED
import japicmp.model.JApiCompatibilityChangeType.INTERFACE_REMOVED
import japicmp.model.JApiCompatibilityChangeType.METHOD_NO_LONGER_THROWS_CHECKED_EXCEPTION
import japicmp.model.JApiCompatibilityChangeType.METHOD_NOW_THROWS_CHECKED_EXCEPTION
import japicmp.model.JApiCompatibilityChangeType.METHOD_REMOVED
import japicmp.model.JApiCompatibilityChangeType.METHOD_REMOVED_IN_SUPERCLASS
import japicmp.model.JApiCompatibilityChangeType.METHOD_RETURN_TYPE_CHANGED
import japicmp.model.JApiCompatibilityChangeType.METHOD_RETURN_TYPE_GENERICS_CHANGED
import me.champeau.gradle.japicmp.JapicmpTask
import org.gradle.api.artifacts.component.ModuleComponentIdentifier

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

// Its code moved to ParameterMatcher, ParameterInjector and TypeAssignability (#3371).
val reflectionRecipes = AcceptedApiBreak(
    "org.testng.internal.reflect.ReflectionRecipes",
    CLASS_REMOVED,
    "#4015",
    notDeprecatedReason = "Internal, recorded in CHANGELOG.md with the replacement of each method",
)

// Its code moved to ClassLookup, FactoryMethods, XmlClasses and MethodDiscovery (#3371).
val classHelper = AcceptedApiBreak(
    "org.testng.internal.ClassHelper",
    CLASS_REMOVED,
    "#4020",
    notDeprecatedReason = "Internal, recorded in CHANGELOG.md with the replacement of each method",
)

// They moved to org.testng.internal.parameters, with the same names (#3371).
val movedToInternalParameters = listOf(
    "AbstractMethodMatcher",
    "AbstractNodeMethodMatcher",
    "ArrayEndingMethodMatcher",
    "DataProviderMethodMatcher",
    "DirectMethodMatcher",
    "InjectableParameter",
    "MethodMatcher",
    "MethodMatcherContext",
    "MethodMatcherException",
    "ResolvedParameters",
).map {
    AcceptedApiBreak(
        "org.testng.internal.reflect.$it", CLASS_REMOVED, "#4024",
        notDeprecatedReason = "Internal, moved to org.testng.internal.parameters",
    )
}

// They moved to org.testng.internal.result, with the same names (#4026). The other entries are the
// types that implement them or have them in a signature.
val movedToInternalResult = listOf(
    "org.testng.internal.Attributes",
    "org.testng.internal.ITestResultNotifier",
    "org.testng.internal.LiteWeightTestNGMethod",
    "org.testng.internal.invokers.IInvocationStatus",
).map {
    AcceptedApiBreak(it, CLASS_REMOVED, "#4029", notDeprecatedReason = "Internal, moved to org.testng.internal.result")
} + listOf(
    "org.testng.TestRunner" to "org.testng.internal.ITestResultNotifier",
    "org.testng.internal.BaseTestMethod" to "org.testng.internal.invokers.IInvocationStatus",
    "org.testng.internal.ConfigurationMethod" to "org.testng.internal.invokers.IInvocationStatus",
    "org.testng.internal.FactoryMethod" to "org.testng.internal.invokers.IInvocationStatus",
    "org.testng.internal.TestNGMethod" to "org.testng.internal.invokers.IInvocationStatus",
    "org.testng.internal.TestResult" to "org.testng.internal.invokers.IInvocationStatus",
).map { (className, moved) ->
    AcceptedApiBreak(
        className, INTERFACE_REMOVED, "#4029", ApiElement.implementedInterface(moved),
        notDeprecatedReason = "Internal interface, moved to org.testng.internal.result",
    )
} + listOf(
    AcceptedApiBreak(
        "org.testng.internal.invokers.Invoker", CONSTRUCTOR_REMOVED, "#4029",
        ApiElement.constructor(
            "org.testng.internal.IConfiguration", "org.testng.ITestContext",
            "org.testng.internal.ITestResultNotifier", "org.testng.SuiteRunState", "boolean",
            "java.util.Collection", "java.util.List", "org.testng.DataProviderHolder",
            "org.testng.internal.ParameterResolverHolder", "org.testng.IConfigurationListener",
            "org.testng.ISuiteRunnerListener",
        ),
        notDeprecatedReason = "Internal, a parameter type moved to org.testng.internal.result",
    ),
    AcceptedApiBreak(
        "org.testng.internal.invokers.ITestInvoker", METHOD_RETURN_TYPE_CHANGED, "#4029",
        ApiElement.method("getNotifier"),
        notDeprecatedReason = "Internal, the return type moved to org.testng.internal.result",
    ),
)

// They moved to org.testng.internal.concurrent, with the same names (#4026). invokeWithTimeout
// declares one of them, ThreadExecutionException.
val movedToInternalConcurrent = listOf(
    "Async",
    "ExecutionOutcome",
    "TestNGThreadFactory",
    "ThreadExecutionException",
    "ThreadUtil",
).map {
    AcceptedApiBreak(
        "org.testng.internal.thread.$it", CLASS_REMOVED, "#4035",
        notDeprecatedReason = "Internal, moved to org.testng.internal.concurrent",
    )
} + listOf(METHOD_NOW_THROWS_CHECKED_EXCEPTION, METHOD_NO_LONGER_THROWS_CHECKED_EXCEPTION).flatMap { change ->
    val parameters = arrayOf(
        "org.testng.internal.IConfiguration", "org.testng.ITestNGMethod", "java.lang.Object",
        "java.lang.Object[]", "org.testng.ITestResult",
    )
    listOf(parameters, parameters + "org.testng.IHookable").map {
        AcceptedApiBreak(
            "org.testng.internal.invokers.MethodInvocationHelper", change, "#4035",
            ApiElement.method("invokeWithTimeout", *it),
            notDeprecatedReason = "Internal, ThreadExecutionException moved to org.testng.internal.concurrent",
        )
    }
}

// They moved to org.testng.internal.instance, with the same names (#4026).
val movedToInternalInstance = listOf(
    "DefaultTestObjectFactory",
    "Dispenser",
    "GuiceBackedInjectorFactory",
    "IObjectDispenser",
    "ObjectFactoryImpl",
).map {
    AcceptedApiBreak(
        "org.testng.internal.objects.$it", CLASS_REMOVED, "#4038",
        notDeprecatedReason = "Internal, moved to org.testng.internal.instance",
    )
}

// The command line classes moved to org.testng:testng-cli, with the same names (#2736).
// PublishedBytecodeTest checks that they stay out of the jar.
val movedToTestngCli = listOf(
    "org.testng.cli.AbstractCliRunner",
    "org.testng.cli.CliConfigurer",
    "org.testng.cli.CliOptions",
    "org.testng.cli.CliParseException",
).map {
    AcceptedApiBreak(it, CLASS_REMOVED, "#3961", notDeprecatedReason = "Moved to org.testng:testng-cli")
}

// The classes that need JCommander moved to org.testng:testng-cli-jcommander, with the same names. It
// has its own repository and its own releases (#4066). The deprecated org.testng.Converter is removed:
// org.testng.cli.jcommander.Converter replaces it.
val movedToTestngCliJcommander = listOf(
    "org.testng.cli.jcommander.Converter",
    "org.testng.cli.jcommander.JCommanderCliRunner",
    "org.testng.cli.jcommander.JCommanderOptions",
).map {
    AcceptedApiBreak(it, CLASS_REMOVED, "#4066", notDeprecatedReason = "Moved to org.testng:testng-cli-jcommander")
} + AcceptedApiBreak("org.testng.Converter", CLASS_REMOVED, "#3961")

// The code that runs scripts moved to org.testng:testng-script (#3746). These two methods returned the
// package-private ScriptMethodSelector, which moved with it.
val scriptSelectorReturnType = listOf(
    ApiElement.method("getScriptSelector", "org.testng.xml.XmlScript"),
    ApiElement.method("getScriptSelector", "org.testng.xml.XmlScript", "boolean"),
).flatMap { method ->
    listOf(METHOD_RETURN_TYPE_CHANGED, METHOD_RETURN_TYPE_GENERICS_CHANGED).map { change ->
        AcceptedApiBreak(
            "org.testng.internal.ScriptSelectorFactory", change, "#3962", method,
            notDeprecatedReason = "Internal, and it returned a class that no other package can name",
        )
    }
}

// YAML support moved to org.testng:testng-yaml, in the package org.testng.yaml (#2736). The package
// changed because the module path does not let two jars share org.testng.internal.
val movedToTestngYaml = listOf(
    "org.testng.internal.Yaml",
    "org.testng.internal.YamlParser",
).map {
    AcceptedApiBreak(it, CLASS_REMOVED, "#3993", notDeprecatedReason = "Moved to org.testng:testng-yaml, package org.testng.yaml")
}

// The factory methods of org.testng.collections that 7.13.0 deprecated for removal (#3653).
// Lists.newArrayList() stays for now: the ReportPortal agent calls it.
val removedCollectionFactories = listOf(
    "Lists" to ApiElement.method("newArrayList", "int"),
    "Lists" to ApiElement.method("newArrayList", "java.lang.Object[]"),
    "Lists" to ApiElement.method("newArrayList", "java.lang.Object[][]"),
    "Lists" to ApiElement.method("newArrayList", "java.util.Collection"),
    "Lists" to ApiElement.method("newArrayList", "java.util.Iterator"),
    "Lists" to ApiElement.method("newLinkedList"),
    "Lists" to ApiElement.method("newLinkedList", "java.util.Collection"),
    "Maps" to ApiElement.method("newConcurrentMap"),
    "Maps" to ApiElement.method("newHashMap"),
    "Maps" to ApiElement.method("newHashMap", "java.util.Map"),
    "Maps" to ApiElement.method("newHashtable"),
    "Maps" to ApiElement.method("newLinkedHashMap"),
    "Maps" to ApiElement.method("synchronizedLinkedHashMap"),
).map { (className, method) ->
    AcceptedApiBreak("org.testng.collections.$className", METHOD_REMOVED, "#3998", method)
} + AcceptedApiBreak(
    "org.testng.collections.Sets", CLASS_REMOVED, "#3998",
    notDeprecatedReason = "All its methods were deprecated for removal",
)

// XmlSuite.toXml() and XmlTest.toXml(String) stay. The other classes of a suite no longer write
// themselves alone (#3653).
val removedXmlFragments = listOf(
    "XmlClass", "XmlDefine", "XmlDependencies", "XmlGroups", "XmlInclude", "XmlMethodSelector",
    "XmlMethodSelectors", "XmlPackage", "XmlRun",
).map {
    AcceptedApiBreak("org.testng.xml.$it", METHOD_REMOVED, "#4003", ApiElement.method("toXml", "java.lang.String"))
} + AcceptedApiBreak(
    "org.testng.xml.XmlUtils", METHOD_REMOVED, "#4003",
    ApiElement.method("dumpParameters", "org.testng.reporters.XMLStringBuffer", "java.util.Map"),
)

// Deprecated types that TestNG does not use (#3653). Gradle looks up IConfigurationListener before
// IConfigurationListener2.
val removedDeprecatedTypes = listOf(
    "org.testng.ConversionUtils",
    "org.testng.IConfigurationListener2",
    "org.testng.reporters.SuiteHTMLReporter",
    "org.testng.thread.ITestNGThreadPoolExecutor",
).map { AcceptedApiBreak(it, CLASS_REMOVED, "#4006") }

// Deprecated methods that TestNG no longer calls, each with a replacement or without any effect.
val removedDeprecatedMethods = listOf(
    "org.testng.IClass" to ApiElement.method("addInstance", "java.lang.Object"),
    "org.testng.IClass" to ApiElement.method("getInstances", "boolean", "java.lang.String"),
    "org.testng.ITestNGMethod" to ApiElement.method("getFactoryMethodParamsInfo"),
    "org.testng.TestNG" to ApiElement.method("validateCommandLineParameters", "org.testng.CommandLineArgs"),
    "org.testng.internal.IParameterInfo" to ApiElement.method("getIndex"),
    "org.testng.internal.Parameters" to ApiElement.method(
        "injectParameters", "java.lang.Object[]", "java.lang.reflect.Method", "org.testng.ITestContext",
    ),
    "org.testng.internal.TestListenerHelper" to ApiElement.method(
        "createListenerFactory",
        "org.testng.ITestObjectFactory", "org.testng.internal.TestNGClassFinder", "java.lang.Class",
        "org.testng.ITestContext",
    ),
    "org.testng.internal.TestResult" to ApiElement.method("setParameterIndex", "int"),
    "org.testng.reporters.AbstractXmlReporter" to ApiElement.method(
        "setDurationAttributes",
        "org.testng.reporters.XMLReporterConfig", "java.util.Properties", "java.util.Date", "java.util.Date",
    ),
).map { (className, method) -> AcceptedApiBreak(className, METHOD_REMOVED, "#4009", method) } +
    // japicmp also reports each subclass, on the class itself, which is not deprecated.
    listOf(
        "org.testng.internal.ConfigurationMethod" to "getFactoryMethodParamsInfo",
        "org.testng.internal.FactoryMethod" to "getFactoryMethodParamsInfo",
        "org.testng.internal.TestNGMethod" to "getFactoryMethodParamsInfo",
        "org.testng.reporters.PerSuiteXMLReporter" to "setDurationAttributes",
        "org.testng.reporters.XMLReporter" to "setDurationAttributes",
    ).map { (className, method) ->
        AcceptedApiBreak(
            className, METHOD_REMOVED_IN_SUPERCLASS, "#4009",
            notDeprecatedReason = "The inherited method $method was deprecated.",
        )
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
        acceptedBreaks = movedToTestngAsserts + movedToTestngCli + movedToTestngCliJcommander + movedToTestngYaml +
            scriptSelectorReturnType + removedCollectionFactories + removedXmlFragments +
            removedDeprecatedTypes + removedDeprecatedMethods + listOf(
            AcceptedApiBreak("org.testng.TestNG", METHOD_REMOVED, "#3964", ApiElement.method("main", "java.lang.String[]")),
            AcceptedApiBreak("org.testng.TestNG", METHOD_REMOVED, "#3964", ApiElement.method("privateMain", "java.lang.String[]", "org.testng.ITestListener")),
            AcceptedApiBreak(
                "org.testng.util.Strings", METHOD_REMOVED, "#4037",
                ApiElement.method("join", "java.lang.String", "java.lang.String[]"),
                notDeprecatedReason = "Kept for a caller that does not exist, recorded in CHANGELOG.md. Use String.join.",
            ),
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
                "org.testng.internal.Utils", METHOD_REMOVED, "#3997",
                ApiElement.method("openWriter", "java.lang.String", "java.lang.String"),
                notDeprecatedReason = "Internal, recorded in CHANGELOG.md. Use writeUtf8File with a callback.",
            ),
            AcceptedApiBreak(
                "org.testng.internal.protocols.Processor", METHOD_REMOVED, "#3956",
                ApiElement.method(
                    "findClassesInDirPackage",
                    "java.lang.String", "java.util.List", "java.util.List", "java.lang.String", "boolean",
                ),
                notDeprecatedReason = "Internal, recorded in CHANGELOG.md. The directory is a Path.",
            ),
        ) + reflectionRecipes + classHelper + movedToInternalParameters + movedToInternalResult +
            movedToInternalConcurrent + movedToInternalInstance,
    )

    // A local copy: the lambda would otherwise capture this script, which the configuration cache
    // cannot serialize.
    val skipped = skip
    onlyIf("skipApiCompatibility is false") { !skipped }
}

// The classes of movedToTestngCli, as a consumer of testng-cli gets them: the same gate compares
// them with the release that still had them in testng.jar. Only the package org.testng.cli counts,
// because the check above covers the rest of that jar.
fun testngCli() = project.dependencies.create(project(":testng-cli")) as ModuleDependency

val cliJar = configurations.detachedConfiguration(testngCli()).apply {
    isTransitive = false
    javaRuntimeLibrary()
}
val cliClasspath = configurations.detachedConfiguration(testngCli()).apply { javaRuntimeLibrary() }

val japicmpCli = tasks.register<JapicmpTask>("japicmpCli") {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    description = "Compares the API of testng-cli with the same classes of TestNG $baselineVersion"

    oldArchives.from(baselineJar)
    oldClasspath.from(baselineClasspath)
    newArchives.from(cliJar)
    newClasspath.from(cliClasspath)

    configureApiCompatibilityGate(
        blocking = blocking,
        packages = provider { listOf("org.testng.cli") },
        reportDirectory = layout.buildDirectory.dir("reports/japicmp-cli"),
    )

    val skipped = skip
    onlyIf("skipApiCompatibility is false") { !skipped }
}

tasks.named("check") {
    dependsOn(japicmp, japicmpCli)
}
