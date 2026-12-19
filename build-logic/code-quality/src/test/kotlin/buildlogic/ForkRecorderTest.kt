package buildlogic

import buildlogic.VerifyTestExecution.Outcome
import java.io.File
import java.lang.reflect.Proxy
import java.nio.file.Files
import org.gradle.api.GradleException
import org.gradle.api.tasks.testing.TestDescriptor
import org.gradle.api.tasks.testing.TestResult
import org.gradle.api.tasks.testing.TestResult.ResultType
import org.testng.annotations.Test

/**
 * Tests how [ForkRecorder] writes the fork records, and how [VerifyTestExecution] reads them.
 *
 * The descriptors and the results are proxies that answer only what the recorder asks, so a method
 * that Gradle adds to either interface does not break the test.
 */
class ForkRecorderTest {

    private inline fun <reified T> proxy(crossinline answer: (String) -> Any?): T =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { _, method, _ ->
            answer(method.name)
        } as T

    private fun notReached(method: String): Nothing =
        throw UnsupportedOperationException("not reached while recording a fork: $method")

    private fun descriptor(
        name: String,
        parent: TestDescriptor?,
        className: String? = null,
    ): TestDescriptor = proxy { method ->
        when (method) {
            "getName", "toString" -> name
            "getParent" -> parent
            "getClassName" -> className
            else -> notReached(method)
        }
    }

    private fun result(type: ResultType): TestResult = proxy { method ->
        if (method == "getResultType") type else notReached(method)
    }

    // The tree that Gradle reports for testng-core: the run, a suite for each fork, then the suite,
    // the <test> and the class of testng.xml, then the test.
    private val run = descriptor("Gradle Test Run :testng-core:test", null)

    private fun classIn(fork: Int, className: String): TestDescriptor {
        val executor = descriptor("Gradle Test Executor $fork", run)
        val test = descriptor("Regression", descriptor("TestNG", executor))
        return descriptor(className, test, className)
    }

    private fun test(inClass: TestDescriptor, name: String) =
        descriptor(name, inClass, inClass.className)

    private fun newResultsDirectory(): File = Files.createTempDirectory("fork-records").toFile()

    @Test(description = "each fork gets a record of its own, and the records give the outcomes")
    fun eachForkGetsARecordOfItsOwn() {
        val results = newResultsDirectory()
        // A record that an earlier run left goes, so a fork that no longer runs cannot count.
        File(results, FORK_RECORDS).mkdirs()
        File(results, "$FORK_RECORDS/fork-9.txt").writeText("test.A#gone\tPASS\n")
        val recorder = ForkRecorder { results }

        val inFork3 = classIn(3, "test.A")
        val inFork7 = classIn(7, "test.A")
        recorder.afterTest(test(inFork3, "rows[0](a)"), result(ResultType.SUCCESS))
        recorder.afterTest(test(inFork7, "rows[0](a)"), result(ResultType.SUCCESS))
        recorder.afterTest(test(inFork7, "rows[1](b)"), result(ResultType.SKIPPED))
        recorder.afterTest(test(inFork3, "rows[1](b)"), result(ResultType.SKIPPED))
        recorder.afterTest(test(inFork3, "fails"), result(ResultType.FAILURE))
        recorder.afterTest(test(inFork7, "fails"), result(ResultType.FAILURE))
        // A suite that is not the whole run writes nothing.
        recorder.afterSuite(inFork3, result(ResultType.FAILURE))
        assert(File(results, "$FORK_RECORDS/fork-9.txt").exists()) {
            "a class suite wrote the records"
        }
        recorder.afterSuite(run, result(ResultType.FAILURE))

        val records = File(results, FORK_RECORDS).listFiles()!!.toList()
        val written = records.associate { it.name to it.readLines() }
        val record = listOf("test.A#fails\tFAIL", "test.A#rows\tPASS", "test.A#rows\tSKIP")
        assert(written == mapOf("fork-3.txt" to record, "fork-7.txt" to record)) {
            "wrote the wrong records: $written"
        }

        val execution = executionOf(
            records.associate { forkOfRecord(it)!! to readForkRecord(it.name, it.readLines()) }
        )
        assert(
            execution.outcomes == mapOf(
                "test.A#fails" to Outcome("FAIL", 1),
                "test.A#rows" to Outcome(mapOf("PASS" to 1, "SKIP" to 1)),
            )
        ) { "read the wrong outcomes back: ${execution.outcomes}" }
        assert(execution.forksDisagree.isEmpty()) {
            "the forks disagree: ${execution.forksDisagree}"
        }
    }

    @Test(description = "a fork that runs no test gets an empty record, so its tests are missing")
    fun aForkThatRunsNoTestIsCompared() {
        val results = newResultsDirectory()
        val recorder = ForkRecorder { results }
        recorder.beforeSuite(run)
        val inFork3 = classIn(3, "test.A")
        val inFork5 = classIn(5, "test.A")
        // Gradle starts the suite of each fork, and only fork 3 runs a test.
        recorder.beforeSuite(inFork3.parent!!.parent!!.parent!!)
        recorder.beforeSuite(inFork5.parent!!.parent!!.parent!!)
        recorder.afterTest(test(inFork3, "once"), result(ResultType.SUCCESS))
        recorder.afterSuite(run, result(ResultType.SUCCESS))

        val records = File(results, FORK_RECORDS).listFiles()!!.toList()
        val written = records.associate { it.name to it.readLines() }
        val expected =
            mapOf("fork-3.txt" to listOf("test.A#once\tPASS"), "fork-5.txt" to listOf(""))
        assert(written == expected) { "wrote the wrong records: $written" }
        val execution = executionOf(
            records.associate { forkOfRecord(it)!! to readForkRecord(it.name, it.readLines()) }
        )
        val reported = execution.forksDisagree
        assert(reported == mapOf("test.A#once" to "PASS 1 in fork 3, nothing in fork 5")) {
            "did not report the test that fork 5 did not run: $reported"
        }
    }

    @Test(description = "a test outside a test executor stops the task instead of a guess")
    fun aTestOutsideATestExecutorIsRefused() {
        val recorder = ForkRecorder { newResultsDirectory() }
        val outside = descriptor("test.A", descriptor("TestNG", run), "test.A")
        val refused = try {
            recorder.afterTest(test(outside, "once"), result(ResultType.SUCCESS))
            null
        } catch (e: GradleException) {
            e.message
        }
        assert(refused != null && refused.contains("outside a test executor")) {
            "recorded a test whose fork is unknown: $refused"
        }
    }

    @Test(description = "only a fork-<n>.txt file is a fork record")
    fun onlyForkRecordsAreRead() {
        val names =
            listOf("fork-3.txt", "fork-12.txt", "fork-x.txt", "fork-3.txt.bak", "TEST-test.A.xml")
        val forks = names.associateWith { forkOfRecord(File(it)) }
        assert(
            forks == mapOf(
                "fork-3.txt" to "3",
                "fork-12.txt" to "12",
                "fork-x.txt" to null,
                "fork-3.txt.bak" to null,
                "TEST-test.A.xml" to null,
            )
        ) { "read the wrong files as fork records: $forks" }
    }

    @Test(description = "a damaged fork record line stops the build instead of going unread")
    fun aDamagedLineIsRefused() {
        val damaged =
            listOf("test.A#rows PASS", "test.A#rows\tPASSED", "test.A\tPASS", "#rows\tPASS")
        for (line in damaged) {
            val refused = try {
                readForkRecord("fork-1.txt", listOf("test.A#once\tPASS", line))
                null
            } catch (e: GradleException) {
                e.message
            }
            assert(refused == "fork-1.txt: not a fork record line: $line") {
                "read <$line> as a fork record line: $refused"
            }
        }
    }
}
