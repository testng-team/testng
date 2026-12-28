package buildlogic

import java.io.File
import java.nio.file.Files
import org.assertj.core.api.Assertions.assertThat
import org.gradle.testkit.runner.GradleRunner
import org.testng.annotations.Test

/**
 * Checks what `check` runs when the command line excludes the `test` task (GitHub issue #3647).
 *
 * The build tests apply `testng.test-execution` to the projects `:`, `:a`, `:b` and `:b:nested` of
 * a fixture build. Each project also registers a `memoryTest` task and a `verifyMemoryTestExecution`
 * task that depends on it, as testng-core does. The fixture includes a build named `build-logic`
 * with a `:code-quality:test` task, because the plugin makes `check` depend on that task.
 */
class TestTaskExclusionTest {
    @Test
    fun theNameAloneExcludesTheTestTaskOfTheDefaultProjectAndOfTheProjectsBelowIt() {
        assertThat(excludesTestTask(listOf("test"), ":", ":")).isTrue()
        assertThat(excludesTestTask(listOf("test"), ":", ":testng-core")).isTrue()
        assertThat(excludesTestTask(listOf("test"), ":b", ":b")).isTrue()
        assertThat(excludesTestTask(listOf("test"), ":b", ":b:nested")).isTrue()
        assertThat(excludesTestTask(listOf("test"), ":testng-yaml", ":testng-core")).isFalse()
        assertThat(excludesTestTask(listOf("test"), ":b", ":")).isFalse()
        assertThat(excludesTestTask(listOf("test"), ":b", ":bb")).isFalse()
    }

    @Test
    fun anAbsolutePathExcludesTheTestTaskOfThatProjectOnly() {
        assertThat(excludesTestTask(listOf(":testng-core:test"), ":", ":testng-core")).isTrue()
        assertThat(excludesTestTask(listOf(":testng-core:test"), ":testng-yaml", ":testng-core")).isTrue()
        assertThat(excludesTestTask(listOf(":testng-core:test"), ":", ":testng-yaml")).isFalse()
        assertThat(excludesTestTask(listOf(":test"), ":b", ":")).isTrue()
        assertThat(excludesTestTask(listOf(":test"), ":", ":testng-core")).isFalse()
    }

    @Test
    fun aRelativePathExcludesTheTestTaskOfThatProjectFromTheDefaultProject() {
        assertThat(excludesTestTask(listOf("testng-core:test"), ":", ":testng-core")).isTrue()
        assertThat(excludesTestTask(listOf("testng-core:test"), ":", ":testng-yaml")).isFalse()
        assertThat(excludesTestTask(listOf("testng-core:test"), ":testng-yaml", ":testng-core")).isFalse()
        assertThat(excludesTestTask(listOf("nested:test"), ":b", ":b:nested")).isTrue()
        assertThat(excludesTestTask(listOf("nested:test"), ":", ":b:nested")).isFalse()
        assertThat(excludesTestTask(listOf("b:nested:test"), ":", ":b:nested")).isTrue()
    }

    @Test
    fun anotherTaskDoesNotExcludeTheTestTask() {
        assertThat(excludesTestTask(emptyList(), ":", ":testng-core")).isFalse()
        val others = listOf("memoryTest", "javadoc", ":testng-core:testClasses", "testng-core:testClasses")
        assertThat(excludesTestTask(others, ":", ":testng-core")).isFalse()
    }

    @Test
    fun checkRunsTheTestsAndTheirVerification() {
        val plan = plannedTasks(arguments = listOf("check"))
        for (project in listOf(":", ":a", ":b", ":b:nested")) {
            assertRuns(plan, project, true)
        }
        assertThat(plan).contains(":build-logic:code-quality:test")
    }

    @Test
    fun checkWithoutTheTestTaskRunsNothingThatNeedsTheTests() {
        val plan = plannedTasks(arguments = listOf("check", "-x", "test"))
        assertThat(plan).contains(":check")
        for (project in listOf(":", ":a", ":b", ":b:nested")) {
            assertRuns(plan, project, false)
        }
        assertThat(plan).doesNotContain(":build-logic:code-quality:test")
    }

    @Test
    fun anAbsolutePathLeavesOutTheTasksThatNeedTheTestsOfThatProjectOnly() {
        val plan = plannedTasks(arguments = listOf("check", "-x", ":b:test"))
        assertRuns(plan, ":b", false)
        assertRuns(plan, ":", true)
        assertRuns(plan, ":a", true)
        assertRuns(plan, ":b:nested", true)
        assertThat(plan).contains(":build-logic:code-quality:test")
    }

    @Test
    fun aRelativePathLeavesOutTheTasksThatNeedTheTestsOfThatProjectOnly() {
        val plan = plannedTasks(arguments = listOf("check", "-x", "b:test"))
        assertRuns(plan, ":b", false)
        assertRuns(plan, ":", true)
        assertRuns(plan, ":a", true)
        assertRuns(plan, ":b:nested", true)
    }

    @Test
    fun withTheProjectDirectoryOptionTheNameAloneFollowsThatProject() {
        val plan = plannedTasks(arguments = listOf("-p", "b", "check", ":a:check", "-x", "test"))
        assertRuns(plan, ":b", false)
        assertRuns(plan, ":b:nested", false)
        assertRuns(plan, ":a", true)
    }

    @Test
    fun fromASubprojectTheNameAloneFollowsThatProject() {
        val plan = plannedTasks(directory = "b", arguments = listOf("check", ":a:check", "-x", "test"))
        assertRuns(plan, ":b", false)
        assertRuns(plan, ":b:nested", false)
        assertRuns(plan, ":a", true)
    }

    @Test
    fun fromASubprojectAPathFollowsThatProjectOrTheRootProject() {
        val plan = plannedTasks(
            directory = "b",
            arguments = listOf(":check", ":a:check", "check", "-x", "nested:test", "-x", ":a:test"),
        )
        assertRuns(plan, ":b:nested", false)
        assertRuns(plan, ":a", false)
        assertRuns(plan, ":b", true)
        assertRuns(plan, ":", true)
    }

    @Test
    fun aVerificationTaskThatTheCommandLineNamesStillRuns() {
        val plan = plannedTasks(
            arguments = listOf(
                ":b:verifyTestExecution",
                ":b:verifyMemoryTestExecution",
                ":build-logic:code-quality:test",
                "-x",
                "test",
            ),
        )
        assertThat(plan).contains(":b:verifyTestExecution")
        assertThat(plan).contains(":b:verifyMemoryTestExecution")
        assertThat(plan).contains(":b:memoryTest")
        assertThat(plan).contains(":build-logic:code-quality:test")
        assertThat(plan).doesNotContain(":b:test")
    }

    /**
     * Asserts that [plan] runs the tasks that need the tests of [project], or none of them. A task
     * that the command line excludes is never in the plan, so the plan of `check` holds the test
     * task too when [expected] is `true`.
     */
    private fun assertRuns(plan: Set<String>, project: String, expected: Boolean) {
        val prefix = if (project == ":") ":" else "$project:"
        val tasks = listOf("compileTestJava", "test", "verifyTestExecution", "memoryTest", "verifyMemoryTestExecution")
        for (task in tasks) {
            assertThat(prefix + task in plan).describedAs("$prefix$task in $plan").isEqualTo(expected)
        }
    }

    /**
     * Runs [arguments] with `--dry-run` on the fixture build, from its [directory], and returns the
     * paths of the tasks it plans.
     */
    private fun plannedTasks(directory: String = ".", arguments: List<String>): Set<String> {
        val build = Files.createTempDirectory("test-task-exclusion").toFile()
        try {
            File(build, "settings.gradle.kts").writeText(
                """
                rootProject.name = "fixture"
                includeBuild("build-logic")
                include("a", "b", "b:nested")
                """.trimIndent()
            )
            for (project in listOf(".", "a", "b", "b/nested")) {
                File(build, project).mkdirs()
                File(build, "$project/build.gradle.kts").writeText(
                    """
                    plugins {
                        id("testng.test-execution")
                    }

                    val memoryTest by tasks.registering(Test::class)

                    tasks.register<buildlogic.VerifyTestExecution>("verifyMemoryTestExecution") {
                        dependsOn(memoryTest)
                    }
                    """.trimIndent()
                )
            }
            val includedBuild = File(build, "build-logic").apply { mkdirs() }
            File(includedBuild, "settings.gradle.kts").writeText("include(\"code-quality\")\n")
            File(includedBuild, "code-quality").mkdirs()
            File(includedBuild, "code-quality/build.gradle.kts").writeText("tasks.register(\"test\")\n")
            val output = GradleRunner.create()
                .withProjectDir(File(build, directory))
                .withPluginClasspath()
                .withArguments(listOf("--stacktrace", "--dry-run") + arguments)
                .build()
                .output
            return output.lines()
                .filter { it.endsWith(" SKIPPED") }
                .map { it.removeSuffix(" SKIPPED") }
                .toSet()
        } finally {
            build.deleteRecursively()
        }
    }
}
