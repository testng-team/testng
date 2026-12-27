plugins {
    id("testng.repositories")
    id("build-logic.build-params")
    id("idea")
    id("com.gradleup.nmcp.aggregation") version "1.6.2"
    id("org.openrewrite.rewrite") version "7.39.0"
    id("testng.writing-style")
}

dependencies {
    rewrite(platform("org.openrewrite.recipe:rewrite-recipe-bom:3.37.0"))
    rewrite("org.openrewrite.recipe:rewrite-static-analysis")
    rewrite("org.openrewrite.recipe:rewrite-migrate-java")
}

rewrite {
    // The recipe list lives in rewrite.yml, which documents why the upstream composites
    // (CommonStaticAnalysis, CodeCleanup, Java8toJava11) are not used directly.
    activeRecipe("org.testng.build.ModernizeMainSources")

    // Makes OpenRewrite lay imports out the way google-java-format does, so its output does not
    // have to be corrected by autostyleApply. rewrite.yml explains the measurement behind this.
    activeStyle("org.testng.build.ImportLayout")

    // exclusion() matches file paths, not recipe names.
    exclusion(
        // Test sources are out of scope: test/** mixes real tests with fixture classes whose
        // method names, declaration order and finalize() presence are what the surrounding
        // tests assert on, and testng.xml references test classes by FQN.
        "**/src/test/**",
        // Nothing here rewrites build scripts, and .gradle.kts would be routed to the
        // experimental Kotlin parser for no benefit. This also covers build-logic/ and
        // build-logic-commons/, whose tracked files are all .kt or .gradle.kts.
        "**/*.gradle.kts",
        "**/*.kt",
        "**/*.groovy",
    )

    // rewriteDryRun is a manual maintenance task by default. CI turns this on so the gate is
    // the Gradle task itself, so the command in .github/CONTRIBUTING.md reproduces the CI check.
    failOnDryRunResults = buildParameters.failOnRewriteDryRun

    // By default the plugin logs these two problems and goes on. A source file that does not parse,
    // or a recipe that does not load, is then left out, and the check passes without it.
    throwOnParseFailures = true
    failOnInvalidActiveRecipes = true
}

// The rewrite tasks belong to the root project and resolve the classpaths of the subprojects while
// they run. Gradle refuses that in a parallel build. The plugin only logs the refusal, and parses
// the sources without the types of the project and its dependencies. No option of the plugin turns
// that into a failure, so stop here, before the build compiles anything.
gradle.taskGraph.whenReady {
    val rewriteTask = listOf(":rewriteDryRun", ":rewriteRun").firstOrNull { hasTask(it) }
    if (rewriteTask != null && gradle.startParameter.isParallelProjectExecutionEnabled) {
        throw GradleException(
            "$rewriteTask cannot resolve the project classpaths in a parallel build. " +
                "Run it again with --no-parallel -Dorg.gradle.jvmargs=-Xmx3g."
        )
    }
}

val String.v: String get() = rootProject.extra["$this.version"] as String
val baseVersion = "testng".v
val isRelease = providers.gradleProperty("release").map { it.toBoolean() }.orElse(false).get()
val buildVersion = if (isRelease) baseVersion else "$baseVersion-SNAPSHOT"
version = buildVersion

println("Building testng $buildVersion")

tasks.register("parameters") {
    group = HelpTasksPlugin.HELP_GROUP
    description = "Displays the supported build parameters."
    dependsOn(gradle.includedBuild("build-logic").task(":build-parameters:parameters"))
}

// Configure Maven Central Portal publishing
nmcpAggregation {
    centralPortal {
        username.set(providers.environmentVariable("CENTRAL_PORTAL_USERNAME"))
        password.set(providers.environmentVariable("CENTRAL_PORTAL_PASSWORD"))
        // A release cannot be taken back, so it waits for a person in the portal unless asked otherwise.
        publishingType.set(providers.gradleProperty("centralPortal.publishingType").orElse("USER_MANAGED"))
        baseUrl.set(providers.gradleProperty("centralPortal.baseUrl"))
    }
}

// The release workflow passes the checksums of a build from another machine (#3670). The comparison
// belongs to the upload task: it then reads the very file that the task sends, after every task that
// can still change it.
tasks.named("nmcpPublishAggregationToCentralPortal") {
    // The class of the task is internal to nmcp. This line fails when nmcp renames the property.
    val bundle = property("inputFile") as RegularFileProperty
    val script = layout.projectDirectory.file("scripts/bundle-checksums.sh").asFile
    val expectedChecksums = providers.gradleProperty("centralPortal.expectedChecksums")
    doFirst {
        val expected = expectedChecksums.orNull?.let { File(it).readLines() } ?: return@doFirst
        val process = ProcessBuilder(script.path, bundle.get().asFile.path)
            .redirectError(ProcessBuilder.Redirect.INHERIT)
            .start()
        val actual = process.inputStream.bufferedReader().readLines()
        if (process.waitFor() != 0) {
            throw GradleException("$script failed, so nothing was uploaded.")
        }
        if (actual != expected) {
            throw GradleException(
                "The bundle differs from the expected checksums, so nothing was uploaded.\n" +
                    (expected - actual.toSet()).joinToString("") { "expected: $it\n" } +
                    (actual - expected.toSet()).joinToString("") { "actual:   $it\n" }
            )
        }
        logger.lifecycle("The ${actual.size} artifacts of the bundle match the expected checksums.")
    }
}

// Projects to publish, listed explicitly. nmcp's
// publishAllProjectsProbablyBreakingProjectIsolation() would discover them, but it feeds Project
// objects to the dependency handler, and that notation is removed in Gradle 10.
dependencies {
    nmcpAggregation(project(":testng"))
    nmcpAggregation(project(":testng-bom"))
    nmcpAggregation(project(":testng-cli"))
    nmcpAggregation(project(":testng-otr"))
    nmcpAggregation(project(":testng-rewrite"))
    nmcpAggregation(project(":testng-script"))
    nmcpAggregation(project(":testng-yaml"))
}

// Guard against the list above and testng-bom drifting: a project that starts publishing without
// being aggregated would silently be missing from the Central Portal deployment.
gradle.projectsEvaluated {
    val aggregated = configurations.getByName("nmcpAggregation")
        .dependencies
        .filterIsInstance<ProjectDependency>()
        .map { it.path }
        .toSet()
    val published = subprojects.filter { it.plugins.hasPlugin("maven-publish") }
    val missing = published.map { it.path }.filterNot { it in aggregated }
    require(missing.isEmpty()) {
        "These projects apply 'maven-publish' but are not aggregated for Maven Central: $missing. " +
            "Add nmcpAggregation(project(\"<path>\")) to the dependencies block in build.gradle.kts."
    }

    val bom = project(":testng-bom")
    val inBom = bom.configurations.getByName("api").dependencyConstraints.map { it.name }
    // testng-otr is an experiment that can change or go away at any time (#3985). The BOM would
    // recommend it, so a user has to name its version.
    val experiments = setOf("testng-otr")
    val notInBom = published.filter { it != bom }.map { it.name }.filterNot { it in inBom || it in experiments }
    require(notInBom.isEmpty()) {
        "These projects apply 'maven-publish' but are not in testng-bom: $notInBom. " +
            "Add them to the constraints in testng-bom/testng-bom-build.gradle.kts."
    }
}

/**
 * Release procedure:
 *   Publishing to Maven Central is now done via the Central Portal API using the com.gradleup.nmcp plugin.
 *
 *   For releases:
 *     Use the GitHub Actions workflow: .github/workflows/publish-maven-central.yml
 *     This will build, sign, and publish artifacts to Maven Central Portal.
 *
 *   For snapshots:
 *     Snapshots are automatically published on push to master via .github/workflows/publish-snapshot.yml
 *
 *   Manual publishing (if needed):
 *     ./gradlew publishAggregationToCentralPortal -Prelease=true
 *
 *   Required environment variables for publishing:
 *     CENTRAL_PORTAL_USERNAME - Your Sonatype account username
 *     CENTRAL_PORTAL_PASSWORD - Your Sonatype account password
 *     SIGNING_PGP_PRIVATE_KEY - PGP private key for signing artifacts
 *     SIGNING_PGP_PASSPHRASE  - Passphrase for the PGP private key
 */

