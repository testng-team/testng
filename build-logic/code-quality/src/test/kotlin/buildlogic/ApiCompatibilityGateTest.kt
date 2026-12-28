package buildlogic

import java.io.File
import java.nio.file.Files
import javax.xml.parsers.DocumentBuilderFactory
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.InstanceOfAssertFactories
import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.testng.annotations.Test
import org.w3c.dom.Element
import org.w3c.dom.Node

/**
 * Runs the API compatibility gate in a real build, on two jars compiled from two versions of one
 * class, and checks that each kind of break fails it, with the change classified as binary and/or
 * source incompatible in the report.
 *
 * The fixture applies the japicmp plugin from the plugin-under-test classpath, which also makes
 * [configureApiCompatibilityGate] visible to its build script. It does not apply
 * `testng.api-compatibility`, which wires `:testng`.
 */
class ApiCompatibilityGateTest {
    @Test
    fun removedPublicMethodFailsTheGate() {
        val gate = runGate(
            v1 = "public class Api { public void kept() {} public void removed() {} }",
            v2 = "public class Api { public void kept() {} }",
        )
        gate.assertFailed(binary = 1, source = 1)
        gate.assertIncompatibilities(
            ApiIncompatibility("fixture.Api", "method removed()", "METHOD_REMOVED", false, false),
        )
    }

    @Test
    fun publicMethodMadePackagePrivateFailsTheGate() {
        val gate = runGate(
            v1 = "public class Api { public void narrowed() {} }",
            v2 = "public class Api { void narrowed() {} }",
        )
        gate.assertFailed(binary = 1, source = 1)
        gate.assertIncompatibilities(
            ApiIncompatibility("fixture.Api", "method narrowed()", "METHOD_LESS_ACCESSIBLE", false, false),
        )
    }

    @Test
    fun protectedMethodMadePackagePrivateFailsTheGate() {
        val gate = runGate(
            v1 = "public class Api { protected void narrowed() {} }",
            v2 = "public class Api { void narrowed() {} }",
        )
        gate.assertFailed(binary = 1, source = 1)
        gate.assertIncompatibilities(
            ApiIncompatibility("fixture.Api", "method narrowed()", "METHOD_LESS_ACCESSIBLE", false, false),
        )
    }

    @Test
    fun changedParameterTypeFailsTheGate() {
        val gate = runGate(
            v1 = "public class Api { public void take(int value) {} }",
            v2 = "public class Api { public void take(long value) {} }",
        )
        // japicmp sees another overload: the old one is removed, the new one is a compatible addition.
        gate.assertFailed(binary = 1, source = 1)
        gate.assertIncompatibilities(
            ApiIncompatibility("fixture.Api", "method take(int)", "METHOD_REMOVED", false, false),
        )
        assertThat(gate.xml).contains("type=\"METHOD_ADDED_TO_PUBLIC_CLASS\"")
    }

    @Test
    fun changedReturnTypeFailsTheGate() {
        val gate = runGate(
            v1 = "public class Api { public int give() { return 0; } }",
            v2 = "public class Api { public long give() { return 0; } }",
        )
        gate.assertFailed(binary = 1, source = 1)
        gate.assertIncompatibilities(
            ApiIncompatibility("fixture.Api", "method give()", "METHOD_RETURN_TYPE_CHANGED", false, false),
        )
    }

    @Test
    fun addedMethodPassesTheGateAndStaysInTheReport() {
        val gate = runGate(
            v1 = "public class Api { public void kept() {} }",
            v2 = "public class Api { public void kept() {} public void added() {} }",
            expectFailure = false,
        )
        assertThat(gate.result.task(":japicmp")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        gate.assertIncompatibilities()
        assertThat(gate.markdown).contains("## Binary incompatibilities (0)")
        assertThat(gate.markdown).contains("## Source incompatibilities (0)")
        assertThat(gate.xml).contains("type=\"METHOD_ADDED_TO_PUBLIC_CLASS\"")
        // The plugin lowercases the modifier with the default locale: tr_TR writes "publıc".
        assertThat(gate.stockMarkdown.lines().filter { it.contains("**`added`**()") })
            .describedAs(gate.stockMarkdown)
            .singleElement(InstanceOfAssertFactories.STRING)
            .startsWith("| Added  |")
    }

    @Test
    fun checkedExceptionAddedIsASourceIncompatibilityOnly() {
        val gate = runGate(
            v1 = "public class Api { public void run() {} }",
            v2 = "public class Api { public void run() throws Exception {} }",
        )
        gate.assertFailed(binary = 0, source = 1)
        gate.assertIncompatibilities(
            ApiIncompatibility("fixture.Api", "method run()", "METHOD_NOW_THROWS_CHECKED_EXCEPTION", true, false),
        )
        val row = "| `fixture.Api` | `method run()` | METHOD_NOW_THROWS_CHECKED_EXCEPTION |"
        val binarySection = gate.markdown.substringAfter("## Binary incompatibilities (0)")
            .substringBefore("## Source incompatibilities")
        assertThat(binarySection).describedAs(gate.markdown).contains("None.")
        assertThat(binarySection).describedAs(gate.markdown).doesNotContain(row)
        assertThat(gate.markdown.substringAfter("## Source incompatibilities (1)"))
            .describedAs(gate.markdown)
            .contains(row)
    }

    @Test
    fun acceptedClassChangePassesTheGateAndIsListed() {
        val gate = runGate(
            v1 = "@Deprecated public class Api { public void kept() {} }",
            v2 = "@Deprecated public final class Api { public void kept() {} }",
            accepted = """AcceptedApiBreak("fixture.Api", CLASS_NOW_NOT_EXTENDABLE, "#1")""",
            expectFailure = false,
        )
        gate.assertAccepted(NOT_EXTENDABLE)
    }

    @Test
    fun otherBreakInAClassWithAnAcceptedChangeFailsTheGate() {
        val gate = runGate(
            v1 = "@Deprecated public class Api { public void kept() {} public void removed() {} }",
            v2 = "@Deprecated public final class Api { public void kept() {} }",
            accepted = """AcceptedApiBreak("fixture.Api", CLASS_NOW_NOT_EXTENDABLE, "#1")""",
        )
        gate.assertFailed(binary = 1, source = 1)
        assertThat(gate.incompatibilities.toSet()).describedAs(gate.xml).isEqualTo(setOf(NOT_EXTENDABLE, REMOVED))
        assertThat(gate.summaryRows(NOT_EXTENDABLE)).describedAs(gate.markdown).isEqualTo(0)
        assertThat(gate.summaryRows(REMOVED)).describedAs(gate.markdown).isEqualTo(2)
    }

    @Test
    fun acceptedRemovalOfADeprecatedMethodPassesTheGate() {
        val gate = runGate(
            v1 = "public class Api { public void kept() {} @Deprecated public void removed(java.util.Map.Entry<String, int[]> e, String... s) {} }",
            v2 = "public class Api { public void kept() {} }",
            accepted = """AcceptedApiBreak("fixture.Api", METHOD_REMOVED, "#1",
                element = ApiElement.method("removed", "java.util.Map\${'$'}Entry", "java.lang.String[]"))""",
            expectFailure = false,
        )
        gate.assertAccepted(
            ApiIncompatibility(
                "fixture.Api", "method removed(java.util.Map\$Entry, java.lang.String[])", "METHOD_REMOVED", false, false,
            ),
        )
        assertThat(gate.markdown).contains("| METHOD_REMOVED | yes | #1 |\n")
    }

    @Test
    fun acceptedRemovalOfAMethodThatWasNotDeprecatedNeedsAReason() {
        val v1 = "public class Api { public void kept() {} public void removed() {} }"
        val v2 = "public class Api { public void kept() {} }"
        val entry = """AcceptedApiBreak("fixture.Api", METHOD_REMOVED, "#1", element = ApiElement.method("removed")"""

        val refused = runGate(v1, v2, accepted = "$entry)")
        refused.assertFailed(binary = 1, source = 1)
        assertThat(refused.summaryRows(REMOVED)).describedAs(refused.markdown).isEqualTo(2)
        assertThat(refused.result.output).contains("does not deprecate, set notDeprecatedReason: fixture.Api")
        assertThat(refused.markdown).contains("| METHOD_REMOVED | no |\n")

        runGate(v1, v2, accepted = """$entry, notDeprecatedReason = "nobody calls it")""", expectFailure = false)
            .assertAccepted(REMOVED)
    }

    @Test
    fun acceptedClassRemovalCoversTheWholeClassAndNothingElse() {
        val v1 = "public class Api { public void kept() {} public void removed() {} " +
            "@Deprecated public static class Old extends java.util.ArrayList<String> implements Runnable " +
            "{ public int field; public void run() {} public static class Inner { public void call() {} } } }"
        val old = """AcceptedApiBreak("fixture.Api\${'$'}Old", CLASS_REMOVED, "#1")"""

        val passing = runGate(v1, "public class Api { public void kept() {} public void removed() {} }", old, expectFailure = false)
        assertThat(passing.result.task(":japicmp")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        val classes = passing.incompatibilities.map { it.className }.toSet()
        assertThat(classes).describedAs(passing.xml).isEqualTo(setOf("fixture.Api\$Old", "fixture.Api\$Old\$Inner"))

        val failing = runGate(v1, "public class Api { public void kept() {} }", old)
        failing.assertFailed(binary = 1, source = 1)
        assertThat(failing.summaryRows(REMOVED)).describedAs(failing.markdown).isEqualTo(2)
    }

    @Test
    fun acceptedRemovalOfAClassThatIsStillThereFailsTheGate() {
        val gate = runGate(
            v1 = "@Deprecated public class Api { public void kept() {} public void removed() {} }",
            v2 = "@Deprecated public class Api { public void kept() {} }",
            accepted = """AcceptedApiBreak("fixture.Api", CLASS_REMOVED, "#1")""",
        )
        gate.assertFailed(binary = 1, source = 1)
        assertThat(gate.summaryRows(REMOVED)).describedAs(gate.markdown).isEqualTo(2)
        assertThat(gate.result.output).contains("accepted break not found")
    }

    @Test
    fun acceptedClassRemovalDoesNotCoverAClassThatIsStillThere() {
        // Old$Extra is nested in Api, not in Old: only its name starts like a class nested in Old.
        val extra = "public static class Old\$Extra { public void kept() {}"
        val gate = runGate(
            v1 = "public class Api { @Deprecated public static class Old {} $extra public void removed() {} } }",
            v2 = "public class Api { $extra } }",
            accepted = """AcceptedApiBreak("fixture.Api\${'$'}Old", CLASS_REMOVED, "#1")""",
        )
        gate.assertFailed(binary = 1, source = 1)
        assertThat(gate.summaryRows(REMOVED.copy(className = "fixture.Api\$Old\$Extra"))).describedAs(gate.markdown).isEqualTo(2)
    }

    @Test
    fun acceptedClassRemovalDoesNotCoverAnotherRemovedClassWithTheSamePrefix() {
        val gate = runGate(
            v1 = "public class Api { @Deprecated public static class Old {} public static class Old\$Extra {} }",
            v2 = "public class Api { }",
            accepted = """AcceptedApiBreak("fixture.Api\${'$'}Old", CLASS_REMOVED, "#1")""",
        )
        // The class, its constructor and its superclass.
        gate.assertFailed(binary = 3, source = 3)
        val extra = ApiIncompatibility("fixture.Api\$Old\$Extra", "class", "CLASS_REMOVED", false, false)
        assertThat(gate.summaryRows(extra)).describedAs(gate.markdown).isEqualTo(2)
    }

    @Test
    fun deprecatedClassWithTheSamePrefixIsNotAReason() {
        val gate = runGate(
            v1 = "public class Api { @Deprecated public static class Old {} " +
                "public static class Old\$Extra { public void removed() {} } }",
            v2 = "public class Api { @Deprecated public static class Old {} public static class Old\$Extra { } }",
            accepted = """AcceptedApiBreak("fixture.Api\${'$'}Old\${'$'}Extra", METHOD_REMOVED, "#1",
                element = ApiElement.method("removed"))""",
        )
        gate.assertFailed(binary = 1, source = 1)
        assertThat(gate.result.output).contains("does not deprecate, set notDeprecatedReason")
    }

    @Test
    fun deprecatedEnclosingClassIsEnoughForTheMembersOfItsNestedClass() {
        val inner = "public static class Inner { public void kept() {}"
        runGate(
            v1 = "@Deprecated public class Api { $inner public void removed() {} } }",
            v2 = "@Deprecated public class Api { $inner } }",
            accepted = """AcceptedApiBreak("fixture.Api\${'$'}Inner", METHOD_REMOVED, "#1",
                element = ApiElement.method("removed"))""",
            expectFailure = false,
        ).assertAccepted(REMOVED.copy(className = "fixture.Api\$Inner"))
    }

    @Test
    fun acceptedClassRemovalCannotNameAMember() {
        val gate = runGate(
            v1 = "public class Api { public static class Old { @Deprecated public void gone() {} } }",
            v2 = "public class Api { }",
            accepted = """AcceptedApiBreak("fixture.Api\${'$'}Old", CLASS_REMOVED, "#1", element = ApiElement.method("gone"))""",
        )
        assertThat(gate.result.task(":japicmp")?.outcome).describedAs(gate.result.output).isEqualTo(TaskOutcome.FAILED)
        assertThat(gate.result.output).contains("accepted break not found")
    }

    @Test
    fun deprecatedConstructorOfANestedClassNeedsNoReason() {
        runGate(
            v1 = "public class Api { public static class Old { public Old() {} @Deprecated public Old(int i) {} } }",
            v2 = "public class Api { public static class Old { public Old() {} } }",
            accepted = """AcceptedApiBreak("fixture.Api\${'$'}Old", CONSTRUCTOR_REMOVED, "#1",
                element = ApiElement.constructor("int"))""",
            expectFailure = false,
        ).assertAccepted(
            ApiIncompatibility("fixture.Api\$Old", "constructor(int)", "CONSTRUCTOR_REMOVED", false, false),
        )
    }

    @Test
    fun acceptedBreakThatMatchesNothingFailsTheGate() {
        val api = "public class Api { public void kept() {} }"
        val gate = runGate(api, api, accepted = """AcceptedApiBreak("fixture.Api", METHOD_REMOVED, "#1", element = ApiElement.method("typo"))""")
        assertThat(gate.result.task(":japicmp")?.outcome).describedAs(gate.result.output).isEqualTo(TaskOutcome.FAILED)
        assertThat(gate.result.output)
            .contains("accepted break not found, remove it or correct it: fixture.Api, method typo(), METHOD_REMOVED (#1)")
    }

    @Test
    fun reportOnlyRunPassesAndWarns() {
        val gate = runGate(
            v1 = "public class Api { public void kept() {} public void removed() {} }",
            v2 = "public class Api { public void kept() {} }",
            accepted = """AcceptedApiBreak("fixture.Api", METHOD_REMOVED, "#1", element = ApiElement.method("typo"))""",
            expectFailure = false,
            blocking = false,
            osgiExportedPackages = """provider { listOf("fixture") }""",
        )
        assertThat(gate.result.task(":japicmp")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        assertThat(gate.result.output)
            .contains("API compatibility (report only): 1 binary and 1 source incompatibilities")
        assertThat(gate.markdown).contains("## Accepted breaks to correct (1)")
        assertThat(gate.markdown).contains("| OSGi-exported | Deprecated in baseline |")
        assertThat(gate.markdown).contains(" | METHOD_REMOVED | yes | no |\n")
    }

    @Test
    fun eachParameterWhoseGenericsChangeCounts() {
        val v1 = "public class Api { @Deprecated public void take(java.util.List<String> a, java.util.Set<String> b) {} }"
        val v2 = "public class Api { @Deprecated public void take(java.util.List<Integer> a, java.util.Set<Integer> b) {} }"
        val change = ApiIncompatibility(
            "fixture.Api", "method take(java.util.List, java.util.Set)", "METHOD_PARAMETER_GENERICS_CHANGED", true, false,
        )

        val failing = runGate(v1, v2)
        failing.assertFailed(binary = 0, source = 2)
        assertThat(failing.incompatibilities).describedAs(failing.xml).isEqualTo(listOf(change, change))

        val passing = runGate(
            v1,
            v2,
            accepted = """AcceptedApiBreak("fixture.Api", METHOD_PARAMETER_GENERICS_CHANGED, "#1",
                element = ApiElement.method("take", "java.util.List", "java.util.Set"))""",
            expectFailure = false,
        )
        assertThat(passing.markdown).contains("## Accepted breaks (2)")
    }

    @Test
    fun reportOnlyResultIsReusedButNotForABlockingRun() {
        val fixture = Fixture(
            v1 = "public class Api { public void kept() {} public void removed() {} }",
            v2 = "public class Api { public void kept() {} }",
            // Known only once the jar is built, as in :testng: the configuration cache has to store the
            // provider, not its value.
            osgiExportedPackages = """v2Jar.flatMap { it.archiveFile }.map { listOf("fixture", it.asFile.name) }""",
        )
        fixture.use {
            val first = it.run(blocking = false)
            assertThat(first.result.task(":japicmp")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
            assertThat(first.result.output).contains("Configuration cache entry stored")

            val second = it.run(blocking = false)
            assertThat(second.result.task(":japicmp")?.outcome).isEqualTo(TaskOutcome.UP_TO_DATE)
            assertThat(second.result.output).contains("Configuration cache entry reused")

            // Runs the rules from the cache entry, instead of reusing their result.
            it.deleteReports()
            val third = it.run(blocking = false)
            assertThat(third.result.task(":japicmp")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
            assertThat(third.result.output).contains("Configuration cache entry reused")
            assertThat(third.markdown).isEqualTo(first.markdown)

            val blocking = it.run(blocking = true, expectFailure = true)
            assertThat(blocking.result.task(":v1Jar")?.outcome).isEqualTo(TaskOutcome.UP_TO_DATE)
            assertThat(blocking.result.task(":v2Jar")?.outcome).isEqualTo(TaskOutcome.UP_TO_DATE)
            blocking.assertFailed(binary = 1, source = 1)
        }
    }

    @Test
    fun rowsFlagOsgiExportedPackagesOnlyWhenTheGateKnowsThem() {
        val v1 = "public class Api { public static class Nested { public void kept() {} public void removed() {} } }"
        val v2 = "public class Api { public static class Nested { public void kept() {} } }"
        fun markdown(exported: String) = runGate(v1, v2, osgiExportedPackages = exported).markdown

        val exported = markdown("""provider { listOf("other", "fixture") }""")
        assertThat(exported).contains("| Change | OSGi-exported |")
        assertThat(exported).contains("| `fixture.Api\$Nested` | `method removed()` | METHOD_REMOVED | yes |")
        val notExported = markdown("""provider { listOf("fixture.other") }""")
        assertThat(notExported).contains("| METHOD_REMOVED | no |")
        assertThat(markdown("null")).doesNotContain("OSGi-exported")
    }

    @Test
    fun genericsChangeOfAParameterBelongsToItsMethod() {
        val gate = runGate(
            v1 = "public class Api { public void take(java.util.List<String> values) {} }",
            v2 = "public class Api { public void take(java.util.List<Integer> values) {} }",
        )
        gate.assertFailed(binary = 0, source = 1)
        gate.assertIncompatibilities(
            ApiIncompatibility("fixture.Api", "method take(java.util.List)", "METHOD_PARAMETER_GENERICS_CHANGED", true, false),
        )
    }

    @Test
    fun identicalApisPassTheGateWithEmptySections() {
        val api = "public class Api { public void kept() {} }"
        val gate = runGate(v1 = api, v2 = api, expectFailure = false)
        assertThat(gate.result.task(":japicmp")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        gate.assertIncompatibilities()
        assertThat(gate.markdown).contains("## Binary incompatibilities (0)")
        assertThat(gate.markdown).contains("## Source incompatibilities (0)")
    }

    private class Gate(val result: BuildResult, reports: File) {
        val xmlFile = File(reports, "report.xml")
        val xml = xmlFile.readText()
        val incompatibilities = readApiIncompatibilities(xmlFile)
        val markdown = File(reports, "summary.md").readText()
        val stockMarkdown = File(reports, "report.md").readText()

        init {
            assertThat(File(reports, "index.html").isFile).isTrue()
            // The rules read japicmp's model, and japicmp writes report.xml from it. The summary must
            // list each break of the XML as many times, in the sections that its flags call for.
            val accepted = section("Accepted breaks")
            val refused = incompatibilities.toMutableList()
            for (row in accepted) {
                assertThat(refused.remove(refused.find { it.row() == row })).describedAs("$row is not in $xml").isTrue()
            }
            assertThat(section("Binary incompatibilities").counts()).describedAs(xml)
                .isEqualTo(refused.filter { !it.binaryCompatible }.rowCounts())
            assertThat(section("Source incompatibilities").counts()).describedAs(xml)
                .isEqualTo(refused.filter { !it.sourceCompatible }.rowCounts())
        }

        /** The type, element and change of each row in a section of summary.md. */
        private fun section(title: String): List<String> =
            markdown.substringAfter("## $title (", "").substringBefore("\n## ").lines()
                .filter { it.startsWith("| `") }
                .map { it.split(" | ").take(3).joinToString(" | ", postfix = " |") }

        private fun List<String>.counts() = groupingBy { it }.eachCount()
        private fun List<ApiIncompatibility>.rowCounts() = map { it.row() }.counts()

        fun assertFailed(binary: Int, source: Int) {
            assertThat(result.task(":japicmp")?.outcome).describedAs(result.output).isEqualTo(TaskOutcome.FAILED)
            assertThat(result.output).doesNotContain("NoSuchMethodError")
            val message = "> API compatibility check failed: $binary binary and $source source incompatibilities, see "
            assertThat(result.output).contains(message)
            assertThat(markdown).contains("## Binary incompatibilities ($binary)")
            assertThat(markdown).contains("## Source incompatibilities ($source)")
        }

        /** The report's incompatible changes are exactly [expected], each also listed in summary.md. */
        fun assertIncompatibilities(vararg expected: ApiIncompatibility) {
            assertThat(incompatibilities).describedAs(xml).isEqualTo(expected.toList())
            for (it in expected) {
                assertThat(summaryRows(it)).describedAs(markdown)
                    .isEqualTo(listOf(it.binaryCompatible, it.sourceCompatible).count { ok -> !ok })
            }
        }

        /** The gate passes, japicmp still reports [expected], and summary.md lists it as accepted only. */
        fun assertAccepted(expected: ApiIncompatibility) {
            assertThat(result.task(":japicmp")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
            assertThat(incompatibilities).describedAs(xml).isEqualTo(listOf(expected))
            assertThat(summaryRows(expected)).describedAs(markdown).isEqualTo(0)
            assertThat(markdown).contains("## Binary incompatibilities (0)")
            assertThat(markdown).contains("## Source incompatibilities (0)")
            assertThat(markdown.substringAfter("## Accepted breaks (1)").lines())
                .describedAs(markdown)
                .anyMatch { it.startsWith(expected.row()) }
        }

        /** How many times the binary and source sections of summary.md list [incompatibility]. */
        fun summaryRows(incompatibility: ApiIncompatibility): Int =
            markdown.substringBefore("## Accepted breaks").lines().count { it.startsWith(incompatibility.row()) }

        private fun ApiIncompatibility.row() = "| `$className` | `$element` | $change |"
    }

    /** Runs the gate once on a [Fixture], then deletes it. */
    private fun runGate(
        v1: String,
        v2: String,
        accepted: String = "",
        expectFailure: Boolean = true,
        blocking: Boolean = true,
        osgiExportedPackages: String = "null",
    ): Gate = Fixture(v1, v2, accepted, osgiExportedPackages).use { it.run(blocking, expectFailure) }

    /**
     * A project that builds `fixture.Api` from [v1] and [v2] into two jars, and compares them.
     * [accepted] and [osgiExportedPackages] are the Kotlin sources of the gate's parameters.
     */
    private class Fixture(v1: String, v2: String, accepted: String = "", osgiExportedPackages: String = "null") : AutoCloseable {
        private val project = Files.createTempDirectory("api-compatibility-gate").toFile()
        private val reports = File(project, "build/reports/japicmp")

        init {
            File(project, "settings.gradle.kts").writeText("rootProject.name = \"fixture\"\n")
            File(project, "build.gradle.kts").writeText(
                BUILD_SCRIPT.replace("ACCEPTED", accepted).replace("EXPORTED", osgiExportedPackages)
            )
            for ((version, source) in listOf("v1" to v1, "v2" to v2)) {
                File(project, "src/$version/java/fixture/Api.java").apply { parentFile.mkdirs() }
                    .writeText("package fixture;\n\n$source\n")
            }
        }

        fun run(blocking: Boolean, expectFailure: Boolean = false): Gate {
            val runner = GradleRunner.create()
                .withProjectDir(project)
                .withPluginClasspath()
                .withArguments("--stacktrace", "--configuration-cache", "-Pblocking=$blocking", "japicmp")
            val result = if (expectFailure) runner.buildAndFail() else runner.build()
            // A build that fails before japicmp writes no report. Show its output, not a missing file.
            check(File(reports, "report.xml").isFile) { "No japicmp report. Build output:\n${result.output}" }
            return Gate(result, reports)
        }

        fun deleteReports() = check(reports.deleteRecursively())

        override fun close() {
            project.deleteRecursively()
        }
    }

    private companion object {
        val NOT_EXTENDABLE = ApiIncompatibility("fixture.Api", "class", "CLASS_NOW_NOT_EXTENDABLE", false, false)
        val REMOVED = ApiIncompatibility("fixture.Api", "method removed()", "METHOD_REMOVED", false, false)

        val BUILD_SCRIPT =
            """
            import buildlogic.AcceptedApiBreak
            import buildlogic.ApiElement
            import buildlogic.configureApiCompatibilityGate
            import japicmp.model.JApiCompatibilityChangeType.*
            import me.champeau.gradle.japicmp.JapicmpTask

            plugins {
                java
                id("me.champeau.gradle.japicmp")
            }

            // The plugin resolves its JAXB runtime when the task runs, like :testng:japicmp does.
            repositories {
                mavenCentral()
            }

            val v1 = sourceSets.create("v1")
            val v2 = sourceSets.create("v2")
            val v1Jar by tasks.registering(Jar::class) {
                archiveClassifier.set("v1")
                from(v1.output)
            }
            val v2Jar by tasks.registering(Jar::class) {
                archiveClassifier.set("v2")
                from(v2.output)
            }

            tasks.register<JapicmpTask>("japicmp") {
                oldArchives.from(v1Jar)
                oldClasspath.from(v1Jar)
                newArchives.from(v2Jar)
                newClasspath.from(v2Jar)
                configureApiCompatibilityGate(
                    blocking = providers.gradleProperty("blocking").get().toBoolean(),
                    packages = provider { emptyList() },
                    reportDirectory = layout.buildDirectory.dir("reports/japicmp"),
                    osgiExportedPackages = EXPORTED,
                    acceptedBreaks = listOf(ACCEPTED),
                )
            }
            """.trimIndent()
    }
}

/** One compatibility change japicmp found, on [element] of [className]. */
internal data class ApiIncompatibility(
    val className: String,
    val element: String,
    val change: String,
    val binaryCompatible: Boolean,
    val sourceCompatible: Boolean,
)

/** Every incompatible change of a japicmp XML report, in report order: what the summary must list. */
internal fun readApiIncompatibilities(xmlReport: File): List<ApiIncompatibility> {
    val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xmlReport)
    val changes = document.getElementsByTagName("compatibilityChange")
    return (0 until changes.length)
        .map { changes.item(it) as Element }
        .filter { it.getAttribute("binaryCompatible") == "false" || it.getAttribute("sourceCompatible") == "false" }
        .map { change ->
            val owner = generateSequence(change.parentNode) { it.parentNode }
                .filterIsInstance<Element>()
                .first { it.tagName in OWNERS }
            val type = generateSequence<Node>(owner) { it.parentNode }
                .filterIsInstance<Element>()
                .first { it.tagName == "class" }
            ApiIncompatibility(
                className = type.getAttribute("fullyQualifiedName"),
                element = owner.describe(),
                change = change.getAttribute("type"),
                binaryCompatible = change.getAttribute("binaryCompatible") != "false",
                sourceCompatible = change.getAttribute("sourceCompatible") != "false",
            )
        }
}

private val OWNERS = setOf("class", "constructor", "method", "field", "superclass", "interface")

private fun Element.describe(): String = when (tagName) {
    "class" -> "class"
    "method", "constructor" -> {
        val parameters = getElementsByTagName("parameter")
        val types = (0 until parameters.length)
            .map { parameters.item(it) as Element }
            .filter { it.parentNode.parentNode == this }
            .joinToString(", ") { it.getAttribute("type") }
        if (tagName == "constructor") "constructor($types)" else "method ${getAttribute("name")}($types)"
    }
    "field" -> "field ${getAttribute("name")}"
    "superclass" -> "superclass"
    else -> "interface ${getAttribute("fullyQualifiedName")}"
}
