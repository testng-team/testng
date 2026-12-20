package buildlogic

import java.io.File
import org.gradle.api.GradleException
import org.gradle.api.tasks.testing.TestDescriptor
import org.gradle.api.tasks.testing.TestListener
import org.gradle.api.tasks.testing.TestResult

/**
 * The directory, in the results of a test task, that holds one fork record for each fork.
 *
 * The record of fork `n` is `fork-n.txt`. It has one `class#method<TAB>status` line for each
 * invocation that the fork ran, and the status is `PASS`, `SKIP` or `FAIL`. The record of a fork
 * that ran no test is empty.
 */
internal const val FORK_RECORDS = "forks"

/**
 * The version of the fork record format.
 *
 * Each test task has it as an input. Gradle does not see a listener as an input, so without it the
 * build cache could restore the results of a run that wrote no fork records. Change it when the
 * format changes, or when the set of records that a run writes changes.
 *
 * Version 2 writes a record for a fork that runs no test. Version 1 wrote none for such a fork, so
 * the comparison left that fork out. A version 1 result must not be restored as a version 2 one.
 */
internal const val FORK_RECORDS_FORMAT = 2

/**
 * Writes the fork records of a test task, so [VerifyTestExecution] knows which fork ran each
 * invocation.
 *
 * Gradle writes one result file for each class, and that file holds the invocations of every fork.
 * Nothing in the file tells which fork ran an invocation. So forks with different outcomes can add
 * up to the same totals as forks that agree: `PASS 3` in one fork and `PASS 1 SKIP 2` in another
 * add up to `PASS 2 SKIP 1` twice. Gradle tells a listener which fork ran each test, so this
 * listener writes the results down for each fork.
 *
 * [results] gives the directory of the result files. The records go in its [FORK_RECORDS]
 * directory.
 */
class ForkRecorder(private val results: () -> File) : TestListener {

    private val records = sortedMapOf<String, MutableList<String>>()

    @Synchronized
    override fun beforeSuite(suite: TestDescriptor) {
        // A fork gets a record when its suite starts, not at its first test. So a fork that runs
        // no test still has a record, and the comparison reports each test as missing from it.
        forkOf(suite)?.let { records.getOrPut(it) { mutableListOf() } }
    }

    override fun beforeTest(testDescriptor: TestDescriptor) {}

    @Synchronized
    override fun afterTest(testDescriptor: TestDescriptor, result: TestResult) {
        val fork = forkOf(testDescriptor)
            ?: throw GradleException(
                "Gradle reported $testDescriptor outside a test executor, so its fork is " +
                    "unknown. ForkRecorder reads the fork from the suite named " +
                    "'Gradle Test Executor <n>'."
            )
        records.getOrPut(fork) { mutableListOf() } +=
            forkRecordLine(testDescriptor, result.resultType)
    }

    @Synchronized
    override fun afterSuite(suite: TestDescriptor, result: TestResult) {
        // Only the root suite, the whole run of the task, has no parent. Gradle reports it last.
        if (suite.parent != null) return
        val dir = File(results(), FORK_RECORDS)
        dir.deleteRecursively()
        dir.mkdirs()
        // Sorted, so a record does not depend on the order in which the fork ran its tests.
        records.forEach { (fork, lines) ->
            File(dir, "fork-$fork.txt").writeText(lines.sorted().joinToString("\n", postfix = "\n"))
        }
        records.clear()
    }
}

/**
 * The fork that ran [test]: the number of the test executor that holds it, or null when no test
 * executor holds it.
 */
internal fun forkOf(test: TestDescriptor): String? =
    generateSequence(test) { it.parent }
        .firstNotNullOfOrNull { TEST_EXECUTOR.matchEntire(it.name)?.groupValues?.get(1) }

// Gradle gives each fork a suite named "Gradle Test Executor <n>", and the tests of the fork run
// inside it. The name is all that the descriptor tells about the fork. If Gradle renames that
// suite, ForkRecorder stops the test task instead of guessing.
private val TEST_EXECUTOR = Regex("""Gradle Test Executor (\d+)""")

/** The line of [test] in a fork record. */
internal fun forkRecordLine(test: TestDescriptor, resultType: TestResult.ResultType): String {
    val className = test.className
        ?: throw GradleException(
            "Gradle reported $test without a class, so it has no inventory line."
        )
    // "method[3](arg)" is invocation 3 of the method. The index and the data-provider arguments
    // change with the order of the invocations, so the record keeps only the method name. The
    // number of invocations with each status still counts, because losing one, or one that starts
    // to skip, is a regression.
    val method = test.name.substringBefore('[')
    val status = when (resultType) {
        TestResult.ResultType.SUCCESS -> "PASS"
        TestResult.ResultType.SKIPPED -> "SKIP"
        TestResult.ResultType.FAILURE -> "FAIL"
    }
    return "$className#$method\t$status"
}

/** Reads the fork record [name]. A line that is not a fork record line stops the build. */
internal fun readForkRecord(name: String, lines: List<String>): List<TestCaseResult> =
    lines.filter { it.isNotEmpty() }.map { line ->
        val match = FORK_RECORD_LINE.matchEntire(line)
            ?: throw GradleException("$name: not a fork record line: $line")
        val (className, methodName, status) = match.destructured
        TestCaseResult(methodName, className, status)
    }

private val FORK_RECORD_LINE = Regex("""([^#\t]+)#([^#\t]+)\t(PASS|SKIP|FAIL)""")

/** The fork of the record [file], or null when [file] is not a fork record. */
internal fun forkOfRecord(file: File): String? =
    FORK_RECORD_FILE.matchEntire(file.name)?.groupValues?.get(1)

private val FORK_RECORD_FILE = Regex("""fork-(\d+)\.txt""")
