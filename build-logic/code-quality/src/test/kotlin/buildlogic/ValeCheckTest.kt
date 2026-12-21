package buildlogic

import java.io.File
import java.nio.file.Files
import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.SkipException
import org.testng.annotations.Test

class ValeCheckTest {
    private fun task(): ValeCheck =
        ProjectBuilder.builder().build().tasks.register("valeForTest", ValeCheck::class.java).get()

    @Test
    fun addedLinesHandleSingleLineRangesDeletionAndMultipleFiles() {
        val top = File("test-repo").absolutePath
        val added = mutableMapOf<String, MutableSet<Int>>()
        val diff =
            """
            diff --git a/one.md b/one.md
            +++ b/one.md
            @@ -1 +3 @@
            @@ -5,2 +8,3 @@ context
            diff --git a/deleted.md b/deleted.md
            +++ b/deleted.md
            @@ -1,2 +0,0 @@
            diff --git a/gone.md b/gone.md
            +++ /dev/null
            @@ -1 +9 @@
            diff --git a/two.md b/two.md
            +++ b/two.md
            @@ -0,0 +1,2 @@
            """.trimIndent()
        collectAddedLines(top, diff, added)
        assertEquals(added[File(top, "one.md").absolutePath], setOf(3, 8, 9, 10))
        assertEquals(added[File(top, "two.md").absolutePath], setOf(1, 2))
        assertTrue(added[File(top, "deleted.md").absolutePath]!!.isEmpty())
        assertEquals(added.size, 3)
    }

    @Test
    fun repeatedDiffsAccumulateAndMalformedHunksDoNotInventLines() {
        val top = File("test-repo").absolutePath
        val added = mutableMapOf<String, MutableSet<Int>>()
        collectAddedLines(top, "diff --git a/a.md b/a.md\n+++ b/a.md\n@@ -0,0 +2 @@", added)
        collectAddedLines(top, "diff --git a/a.md b/a.md\n+++ b/a.md\n@@ invalid @@\n@@ -0,0 +5,2 @@", added)
        assertEquals(added[File(top, "a.md").absolutePath], setOf(2, 5, 6))
    }

    @Test
    fun findingsAreLimitedToNewLinesUnlessTheWholeFileIsNew() {
        val path = "C:\\repo\\guide.md"
        val changed = ChangedFiles(setOf(path), mapOf(path to setOf(4)), setOf("new.md"))
        assertFalse(changed.introduced("$path:3:1:Rule:old"))
        assertTrue(changed.introduced("$path:4:1:Rule:new"))
        assertFalse(changed.introduced("other.md:4:1:Rule:other"))
        assertTrue(changed.introduced("new.md:99:1:Rule:new file"))
        assertTrue(changed.introduced("Vale diagnostic without a line number"))
    }

    @Test
    fun batchesPreserveOrderAndRespectTheArgumentBudget() {
        val files = (1..100).map { File("folder/" + "x".repeat(140) + it + ".md") }
        val batches = task().batches(files)
        assertTrue(batches.size > 1)
        assertEquals(batches.flatten(), files)
        assertTrue(batches.all { batch -> batch.sumOf { it.absolutePath.length + 1 } <= 8000 })
        assertTrue(task().batches(emptyList()).isEmpty())
        val longPath = File("x".repeat(8100))
        assertEquals(task().batches(listOf(longPath)), listOf(listOf(longPath)))
    }

    private fun tempDir(): File = Files.createTempDirectory("vale-check-test").toFile().also { it.deleteOnExit() }

    private fun script(dir: File, name: String, body: String, executable: Boolean = true): File =
        File(dir, name).also {
            it.writeText("#!/bin/sh\n$body\n")
            it.setExecutable(executable)
        }

    private fun launcher(configured: String?, path: String?, windows: Boolean = false): List<String> =
        task().launcherCommand(configured, path, "3.9.0", windows)

    private fun skipOnWindows(reason: String) {
        if (System.getProperty("os.name").startsWith("Windows")) {
            throw SkipException(reason)
        }
    }

    @Test
    fun valeOnPathIsUsedAndAnEarlierNonExecutableEntryIsSkipped() {
        skipOnWindows("Windows has no executable bit to clear")
        val broken = tempDir().also { script(it, "vale", "exit 0", executable = false) }
        val good = tempDir()
        val vale = script(good, "vale", "exit 0")
        val path = listOf(broken, good).joinToString(File.pathSeparator)
        assertEquals(launcher(null, path), listOf(vale.absolutePath))
    }

    @Test
    fun npxIsTheFallbackWhenPathHasNoVale() {
        val npx = listOf("npx", "--yes", "@vvago/vale@3.9.0")
        assertEquals(launcher(null, null), npx)
        assertEquals(launcher(null, ""), npx)
        assertEquals(launcher(null, tempDir().absolutePath), npx)
        assertEquals(launcher("  ", null), npx)
        assertEquals(launcher(null, null, windows = true), listOf("npx.cmd", "--yes", "@vvago/vale@3.9.0"))
    }

    @Test
    fun windowsLooksForValeExeAndValeBat() {
        val dir = tempDir()
        val bat = File(dir, "vale.bat").also { it.writeText(""); it.setExecutable(true) }
        assertEquals(launcher(null, dir.absolutePath, windows = true), listOf(bat.absolutePath))
        assertEquals(launcher(null, dir.absolutePath), listOf("npx", "--yes", "@vvago/vale@3.9.0"))
    }

    @Test
    fun configuredExecutableWinsOverPathAndMustBeAnExecutableFile() {
        skipOnWindows("Windows has no executable bit to clear")
        val onPath = tempDir().also { script(it, "vale", "exit 0") }
        val configured = script(tempDir(), "my-vale", "exit 0")
        assertEquals(launcher(configured.absolutePath, onPath.absolutePath), listOf(configured.absolutePath))

        val notExecutable = script(tempDir(), "plain", "exit 0", executable = false)
        val ex = expectThrows(GradleException::class.java) { launcher(notExecutable.absolutePath, onPath.absolutePath) }
        assertTrue(ex.message!!.contains(notExecutable.absolutePath))
        expectThrows(GradleException::class.java) { launcher(tempDir().absolutePath, null) }
        expectThrows(GradleException::class.java) { launcher(File(tempDir(), "missing").absolutePath, null) }
    }

    private class Fake(val dir: File, val vale: File, val calls: File)

    private fun fakeVale(lintExit: Int): Fake {
        val dir = tempDir()
        val calls = File(dir, "calls.log")
        val vale =
            script(
                dir,
                "vale",
                """
                if [ "${'$'}1" = "--version" ]; then echo "vale version 3.9.0"; exit 0; fi
                for arg in "${'$'}@"; do last="${'$'}arg"; done
                printf '%s\n' "${'$'}@" >> "${'$'}(dirname "${'$'}0")/calls.log"
                if [ -f "${'$'}last" ]; then echo present >> "${'$'}(dirname "${'$'}0")/existed.log"; fi
                exit $lintExit
                """.trimIndent(),
            )
        return Fake(dir, vale, calls)
    }

    private fun configOnlyTask(fake: Fake): ValeCheck =
        task().also {
            it.workingDirectory.set(fake.dir)
            it.report.set(File(fake.dir, "report.txt"))
            it.valeExecutable.set(fake.vale.absolutePath)
            it.valeVersion.set("3.9.0")
            it.valeNpmVersion.set("3.9.0")
            it.failOnFindings.set(true)
        }

    private fun requireSpacedTmpDir() {
        assertTrue(
            System.getProperty("java.io.tmpdir").contains(' '),
            "build.gradle.kts must start the test JVM with a java.io.tmpdir that contains a space",
        )
    }

    @Test
    fun aConfigurationOnlyChangeLintsOneThrowawayFileAndDeletesIt() {
        skipOnWindows("The fake Vale is a POSIX shell script")
        requireSpacedTmpDir()
        val fake = fakeVale(lintExit = 0)
        val report = File(fake.dir, "report.txt").also { it.writeText("stale finding") }
        configOnlyTask(fake).check()

        // One argument per line, so a space inside the probe path stays inside one argument.
        val args = fake.calls.readLines()
        assertEquals(args.dropLast(1), listOf("--no-exit", "--output=line"))
        val probe = File(args.last())
        assertTrue(probe.isAbsolute)
        assertTrue(probe.name.endsWith(".md"))
        assertTrue(probe.path.contains(' '), "the probe should live under the spaced tmpdir: $probe")
        assertEquals(probe.parentFile, File(System.getProperty("java.io.tmpdir")))
        assertEquals(File(fake.dir, "existed.log").readLines(), listOf("present"))
        assertFalse(probe.exists())
        assertEquals(report.readText(), "")
    }

    @Test
    fun aConfigurationOnlyChangeFailsWhenValeCannotLoadItsRules() {
        skipOnWindows("The fake Vale is a POSIX shell script")
        requireSpacedTmpDir()
        val fake = fakeVale(lintExit = 2)
        val ex = expectThrows(GradleException::class.java) { configOnlyTask(fake).check() }
        assertTrue(ex.message!!.contains("Vale failed to run"))
        assertTrue(ex.message!!.contains("exit 2"))
        val probe = File(fake.calls.readLines().last())
        assertEquals(probe.parentFile, File(System.getProperty("java.io.tmpdir")))
        assertTrue(probe.path.contains(' '))
        assertEquals(File(fake.dir, "existed.log").readLines(), listOf("present"))
        assertFalse(probe.exists())
    }
}
