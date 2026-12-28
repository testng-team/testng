package buildlogic

import java.io.File
import org.assertj.core.api.Assertions.assertThat
import org.gradle.testfixtures.ProjectBuilder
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
        assertThat(added[File(top, "one.md").absolutePath]).isEqualTo(setOf(3, 8, 9, 10))
        assertThat(added[File(top, "two.md").absolutePath]).isEqualTo(setOf(1, 2))
        assertThat(added[File(top, "deleted.md").absolutePath]).isEmpty()
        assertThat(added).hasSize(3)
    }

    @Test
    fun repeatedDiffsAccumulateAndMalformedHunksDoNotInventLines() {
        val top = File("test-repo").absolutePath
        val added = mutableMapOf<String, MutableSet<Int>>()
        collectAddedLines(top, "diff --git a/a.md b/a.md\n+++ b/a.md\n@@ -0,0 +2 @@", added)
        collectAddedLines(top, "diff --git a/a.md b/a.md\n+++ b/a.md\n@@ invalid @@\n@@ -0,0 +5,2 @@", added)
        assertThat(added[File(top, "a.md").absolutePath]).isEqualTo(setOf(2, 5, 6))
    }

    @Test
    fun findingsAreLimitedToNewLinesUnlessTheWholeFileIsNew() {
        val path = "C:\\repo\\guide.md"
        val changed = ChangedFiles(setOf(path), mapOf(path to setOf(4)), setOf("new.md"))
        assertThat(changed.introduced("$path:3:1:Rule:old")).isFalse()
        assertThat(changed.introduced("$path:4:1:Rule:new")).isTrue()
        assertThat(changed.introduced("other.md:4:1:Rule:other")).isFalse()
        assertThat(changed.introduced("new.md:99:1:Rule:new file")).isTrue()
        assertThat(changed.introduced("Vale diagnostic without a line number")).isTrue()
    }

    @Test
    fun batchesPreserveOrderAndRespectTheArgumentBudget() {
        val files = (1..100).map { File("folder/" + "x".repeat(140) + it + ".md") }
        val batches = task().batches(files)
        assertThat(batches).hasSizeGreaterThan(1)
        assertThat(batches.flatten()).isEqualTo(files)
        assertThat(batches).allMatch { batch -> batch.sumOf { it.absolutePath.length + 1 } <= 8000 }
        assertThat(task().batches(emptyList())).isEmpty()
        val longPath = File("x".repeat(8100))
        assertThat(task().batches(listOf(longPath))).isEqualTo(listOf(listOf(longPath)))
    }
}
