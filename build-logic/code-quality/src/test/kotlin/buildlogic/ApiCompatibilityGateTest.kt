package buildlogic

import java.io.File
import java.nio.file.Files
import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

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
        assertTrue(gate.html.contains("<h2>Binary incompatibilities (1)</h2>"), gate.html)
        assertTrue(gate.html.contains("<h2>Source incompatibilities (1)</h2>"), gate.html)
        gate.assertHtmlSummaryAboveTheClasses()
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
        assertTrue(gate.xml.contains("type=\"METHOD_ADDED_TO_PUBLIC_CLASS\""), gate.xml)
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
        assertEquals(gate.result.task(":japicmp")?.outcome, TaskOutcome.SUCCESS)
        gate.assertIncompatibilities()
        assertTrue(gate.markdown.contains("## Binary incompatibilities (0)"), gate.markdown)
        assertTrue(gate.markdown.contains("## Source incompatibilities (0)"), gate.markdown)
        assertTrue(gate.xml.contains("type=\"METHOD_ADDED_TO_PUBLIC_CLASS\""), gate.xml)
        // The plugin lowercases the modifier with the default locale: tr_TR writes "publıc".
        val addedRow = gate.markdown.lines().singleOrNull { it.contains("**`added`**()") }
        assertTrue(addedRow?.startsWith("| Added  |") == true, gate.markdown)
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
        assertTrue(binarySection.contains("None."), gate.markdown)
        assertTrue(!binarySection.contains(row), gate.markdown)
        assertTrue(gate.markdown.substringAfter("## Source incompatibilities (1)").contains(row), gate.markdown)
    }

    @Test
    fun acceptedClassChangePassesTheGateAndIsListed() {
        val gate = runGate(
            v1 = "@Deprecated public class Api { public void kept() {} }",
            v2 = "@Deprecated public final class Api { public void kept() {} }",
            accepted = """AcceptedApiBreak("fixture.Api", "CLASS_NOW_NOT_EXTENDABLE", "#1")""",
            expectFailure = false,
        )
        gate.assertAccepted(NOT_EXTENDABLE)
    }

    @Test
    fun otherBreakInAClassWithAnAcceptedChangeFailsTheGate() {
        val gate = runGate(
            v1 = "@Deprecated public class Api { public void kept() {} public void removed() {} }",
            v2 = "@Deprecated public final class Api { public void kept() {} }",
            accepted = """AcceptedApiBreak("fixture.Api", "CLASS_NOW_NOT_EXTENDABLE", "#1")""",
        )
        gate.assertFailed(binary = 1, source = 1)
        assertEquals(gate.incompatibilities.toSet(), setOf(NOT_EXTENDABLE, REMOVED), gate.xml)
        assertEquals(gate.summaryRows(NOT_EXTENDABLE), 0, gate.markdown)
        assertEquals(gate.summaryRows(REMOVED), 2, gate.markdown)
    }

    @Test
    fun acceptedRemovalOfADeprecatedMethodPassesTheGate() {
        val gate = runGate(
            v1 = "public class Api { public void kept() {} @Deprecated public void removed(java.util.Map.Entry<String, int[]> e, String... s) {} }",
            v2 = "public class Api { public void kept() {} }",
            accepted = """AcceptedApiBreak("fixture.Api", "METHOD_REMOVED", "#1",
                element = "method removed(java.util.Map\${'$'}Entry, java.lang.String[])")""",
            expectFailure = false,
        )
        gate.assertAccepted(
            ApiIncompatibility(
                "fixture.Api", "method removed(java.util.Map\$Entry, java.lang.String[])", "METHOD_REMOVED", false, false,
            ),
        )
        assertTrue(gate.markdown.contains("| METHOD_REMOVED | yes |\n"), gate.markdown)
    }

    @Test
    fun acceptedRemovalOfAMethodThatWasNotDeprecatedNeedsAReason() {
        val v1 = "public class Api { public void kept() {} public void removed() {} }"
        val v2 = "public class Api { public void kept() {} }"
        val entry = """AcceptedApiBreak("fixture.Api", "METHOD_REMOVED", "#1", element = "method removed()""""

        val refused = runGate(v1, v2, accepted = "$entry)")
        refused.assertFailed(binary = 1, source = 1)
        assertEquals(refused.summaryRows(REMOVED), 2, refused.markdown)
        assertTrue(refused.result.output.contains("does not deprecate, set notDeprecatedReason: fixture.Api"), refused.result.output)
        assertTrue(refused.markdown.contains("| METHOD_REMOVED | no |\n"), refused.markdown)

        runGate(v1, v2, accepted = """$entry, notDeprecatedReason = "nobody calls it")""", expectFailure = false)
            .assertAccepted(REMOVED)
    }

    @Test
    fun acceptedClassRemovalCoversTheWholeClassAndNothingElse() {
        val v1 = "public class Api { public void kept() {} public void removed() {} " +
            "@Deprecated public static class Old extends java.util.ArrayList<String> implements Runnable " +
            "{ public int field; public void run() {} public static class Inner { public void call() {} } } }"
        val old = """AcceptedApiBreak("fixture.Api\${'$'}Old", "CLASS_REMOVED", "#1")"""

        val passing = runGate(v1, "public class Api { public void kept() {} public void removed() {} }", old, expectFailure = false)
        assertEquals(passing.result.task(":japicmp")?.outcome, TaskOutcome.SUCCESS)
        val classes = passing.incompatibilities.map { it.className }.toSet()
        assertEquals(classes, setOf("fixture.Api\$Old", "fixture.Api\$Old\$Inner"), passing.xml)

        val failing = runGate(v1, "public class Api { public void kept() {} }", old)
        failing.assertFailed(binary = 1, source = 1)
        assertEquals(failing.summaryRows(REMOVED), 2, failing.markdown)
    }

    @Test
    fun acceptedRemovalOfAClassThatIsStillThereFailsTheGate() {
        val gate = runGate(
            v1 = "@Deprecated public class Api { public void kept() {} public void removed() {} }",
            v2 = "@Deprecated public class Api { public void kept() {} }",
            accepted = """AcceptedApiBreak("fixture.Api", "CLASS_REMOVED", "#1")""",
        )
        gate.assertFailed(binary = 1, source = 1)
        assertEquals(gate.summaryRows(REMOVED), 2, gate.markdown)
        assertTrue(gate.result.output.contains("accepted break not found"), gate.result.output)
    }

    @Test
    fun acceptedClassRemovalDoesNotCoverAClassThatIsStillThere() {
        // Old$Extra is nested in Api, not in Old: only its name starts like a class nested in Old.
        val extra = "public static class Old\$Extra { public void kept() {}"
        val gate = runGate(
            v1 = "public class Api { @Deprecated public static class Old {} $extra public void removed() {} } }",
            v2 = "public class Api { $extra } }",
            accepted = """AcceptedApiBreak("fixture.Api\${'$'}Old", "CLASS_REMOVED", "#1")""",
        )
        gate.assertFailed(binary = 1, source = 1)
        assertEquals(gate.summaryRows(REMOVED.copy(className = "fixture.Api\$Old\$Extra")), 2, gate.markdown)
    }

    @Test
    fun acceptedClassRemovalDoesNotCoverAnotherRemovedClassWithTheSamePrefix() {
        val gate = runGate(
            v1 = "public class Api { @Deprecated public static class Old {} public static class Old\$Extra {} }",
            v2 = "public class Api { }",
            accepted = """AcceptedApiBreak("fixture.Api\${'$'}Old", "CLASS_REMOVED", "#1")""",
        )
        // The class, its constructor and its superclass.
        gate.assertFailed(binary = 3, source = 3)
        val extra = ApiIncompatibility("fixture.Api\$Old\$Extra", "class", "CLASS_REMOVED", false, false)
        assertEquals(gate.summaryRows(extra), 2, gate.markdown)
    }

    @Test
    fun deprecatedClassWithTheSamePrefixIsNotAReason() {
        val gate = runGate(
            v1 = "public class Api { @Deprecated public static class Old {} " +
                "public static class Old\$Extra { public void removed() {} } }",
            v2 = "public class Api { @Deprecated public static class Old {} public static class Old\$Extra { } }",
            accepted = """AcceptedApiBreak("fixture.Api\${'$'}Old\${'$'}Extra", "METHOD_REMOVED", "#1",
                element = "method removed()")""",
        )
        gate.assertFailed(binary = 1, source = 1)
        assertTrue(gate.result.output.contains("does not deprecate, set notDeprecatedReason"), gate.result.output)
    }

    @Test
    fun deprecatedEnclosingClassIsEnoughForTheMembersOfItsNestedClass() {
        val inner = "public static class Inner { public void kept() {}"
        runGate(
            v1 = "@Deprecated public class Api { $inner public void removed() {} } }",
            v2 = "@Deprecated public class Api { $inner } }",
            accepted = """AcceptedApiBreak("fixture.Api\${'$'}Inner", "METHOD_REMOVED", "#1",
                element = "method removed()")""",
            expectFailure = false,
        ).assertAccepted(REMOVED.copy(className = "fixture.Api\$Inner"))
    }

    @Test
    fun acceptedClassRemovalCannotNameAMember() {
        val gate = runGate(
            v1 = "public class Api { public static class Old { @Deprecated public void gone() {} } }",
            v2 = "public class Api { }",
            accepted = """AcceptedApiBreak("fixture.Api\${'$'}Old", "CLASS_REMOVED", "#1", element = "method gone()")""",
        )
        assertEquals(gate.result.task(":japicmp")?.outcome, TaskOutcome.FAILED, gate.result.output)
        assertTrue(gate.result.output.contains("accepted break not found"), gate.result.output)
    }

    @Test
    fun deprecatedConstructorOfANestedClassNeedsNoReason() {
        runGate(
            v1 = "public class Api { public static class Old { public Old() {} @Deprecated public Old(int i) {} } }",
            v2 = "public class Api { public static class Old { public Old() {} } }",
            accepted = """AcceptedApiBreak("fixture.Api\${'$'}Old", "CONSTRUCTOR_REMOVED", "#1",
                element = "constructor Api\${'$'}Old(int)")""",
            expectFailure = false,
        ).assertAccepted(
            ApiIncompatibility("fixture.Api\$Old", "constructor Api\$Old(int)", "CONSTRUCTOR_REMOVED", false, false),
        )
    }

    @Test
    fun acceptedBreakThatMatchesNothingFailsTheGate() {
        val api = "public class Api { public void kept() {} }"
        val gate = runGate(api, api, accepted = """AcceptedApiBreak("fixture.Api", "METHOD_REMOVED", "#1", element = "method typo()")""")
        assertEquals(gate.result.task(":japicmp")?.outcome, TaskOutcome.FAILED, gate.result.output)
        assertTrue(
            gate.result.output.contains("accepted break not found, remove it or correct it: fixture.Api, method typo(), METHOD_REMOVED (#1)"),
            gate.result.output,
        )
    }

    @Test
    fun identicalApisPassTheGateWithEmptySections() {
        val api = "public class Api { public void kept() {} }"
        val gate = runGate(v1 = api, v2 = api, expectFailure = false)
        assertEquals(gate.result.task(":japicmp")?.outcome, TaskOutcome.SUCCESS)
        gate.assertIncompatibilities()
        assertTrue(gate.markdown.contains("## Binary incompatibilities (0)"), gate.markdown)
        assertTrue(gate.markdown.contains("## Source incompatibilities (0)"), gate.markdown)
        assertTrue(gate.html.contains("<h2>Binary incompatibilities (0)</h2>"), gate.html)
        assertTrue(gate.html.contains("<h2>Source incompatibilities (0)</h2>"), gate.html)
        // No results section to anchor on: the summary goes before the stock footer.
        assertTrue(gate.markdown.indexOf("## Source incompatibilities (0)") < gate.markdown.indexOf("*Generated on"), gate.markdown)
        gate.assertHtmlSummaryAboveTheClasses()
    }

    private class Gate(val result: BuildResult, reports: File) {
        val xmlFile = File(reports, "report.xml")
        val xml = xmlFile.readText()
        val incompatibilities = readApiIncompatibilities(xmlFile)
        val markdown = File(reports, "report.md").readText()
        val html = File(reports, "index.html").readText()

        fun assertFailed(binary: Int, source: Int) {
            assertEquals(result.task(":japicmp")?.outcome, TaskOutcome.FAILED, result.output)
            val message = "API compatibility check failed: $binary binary and $source source incompatibilities, see "
            assertTrue(result.output.contains(message), result.output)
            assertTrue(markdown.contains("## Binary incompatibilities ($binary)"), markdown)
            assertTrue(markdown.contains("## Source incompatibilities ($source)"), markdown)
        }

        /** The report's incompatible changes are exactly [expected], each also listed in report.md. */
        fun assertIncompatibilities(vararg expected: ApiIncompatibility) {
            assertEquals(incompatibilities, expected.toList(), xml)
            for (it in expected) {
                assertEquals(summaryRows(it), listOf(it.binaryCompatible, it.sourceCompatible).count { ok -> !ok }, markdown)
            }
        }

        /** The gate passes, japicmp still reports [expected], and report.md lists it as accepted only. */
        fun assertAccepted(expected: ApiIncompatibility) {
            assertEquals(result.task(":japicmp")?.outcome, TaskOutcome.SUCCESS)
            assertEquals(incompatibilities, listOf(expected), xml)
            assertEquals(summaryRows(expected), 0, markdown)
            assertTrue(markdown.contains("## Binary incompatibilities (0)"), markdown)
            assertTrue(markdown.contains("## Source incompatibilities (0)"), markdown)
            assertTrue(markdown.substringAfter("## Accepted breaks (1)").lines().any { it.startsWith(expected.row()) }, markdown)
            assertTrue(html.contains("<h2>Accepted breaks (1)</h2>"), html)
        }

        /** The summary is in the page body of index.html, before the filter bar and the classes. */
        fun assertHtmlSummaryAboveTheClasses() {
            val positions = listOf(
                "<body", "<div class=\"incompatibility-summary\"", "Source incompatibilities (",
                "<div class=\"toolbar\"", "<main class=\"classes\"",
            ).map { html.indexOf(it) }
            assertTrue(positions.first() >= 0 && positions == positions.sorted(), "$positions in $html")
        }

        /** How many times the binary and source sections of report.md list [incompatibility]. */
        fun summaryRows(incompatibility: ApiIncompatibility): Int =
            markdown.substringBefore("## Accepted breaks").lines().count { it.startsWith(incompatibility.row()) }

        private fun ApiIncompatibility.row() = "| `$className` | `$element` | $change |"
    }

    /**
     * Builds `fixture.Api` from [v1] and [v2] into two jars, then runs the blocking gate on them,
     * with [accepted] as the Kotlin source of its accepted breaks.
     * The fixture directory is deleted once its reports are read.
     */
    private fun runGate(v1: String, v2: String, accepted: String = "", expectFailure: Boolean = true): Gate {
        val project = Files.createTempDirectory("api-compatibility-gate").toFile()
        try {
            File(project, "settings.gradle.kts").writeText("rootProject.name = \"fixture\"\n")
            File(project, "build.gradle.kts").writeText(BUILD_SCRIPT.replace("ACCEPTED", accepted))
            for ((version, source) in listOf("v1" to v1, "v2" to v2)) {
                File(project, "src/$version/java/fixture/Api.java").apply { parentFile.mkdirs() }
                    .writeText("package fixture;\n\n$source\n")
            }
            val runner = GradleRunner.create()
                .withProjectDir(project)
                .withPluginClasspath()
                .withArguments("--stacktrace", "japicmp")
            val result = if (expectFailure) runner.buildAndFail() else runner.build()
            val reports = File(project, "build/reports/japicmp")
            // A build that fails before japicmp writes no report. Show its output, not a missing file.
            check(File(reports, "report.xml").isFile) { "No japicmp report. Build output:\n${result.output}" }
            return Gate(result, reports)
        } finally {
            project.deleteRecursively()
        }
    }

    private companion object {
        val NOT_EXTENDABLE = ApiIncompatibility("fixture.Api", "class", "CLASS_NOW_NOT_EXTENDABLE", false, false)
        val REMOVED = ApiIncompatibility("fixture.Api", "method removed()", "METHOD_REMOVED", false, false)

        val BUILD_SCRIPT =
            """
            import buildlogic.AcceptedApiBreak
            import buildlogic.configureApiCompatibilityGate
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
                    blocking = true,
                    packages = provider { emptyList() },
                    reportDirectory = layout.buildDirectory.dir("reports/japicmp"),
                    acceptedBreaks = listOf(ACCEPTED),
                )
            }
            """.trimIndent()
    }
}
