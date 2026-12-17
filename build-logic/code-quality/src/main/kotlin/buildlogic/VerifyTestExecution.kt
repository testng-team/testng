package buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Proves that the tests the suite claims to run actually ran.
 *
 * A test in `testng-core` runs only when `testng.xml` names it, so a class nobody registered is
 * compiled, reviewed, and skipped in silence. GitHub issue #1362 sat like that from 2017 until a
 * package move happened to disturb it. Knowing about the failure mode has not been enough to stop
 * it recurring, so the build checks three things instead:
 *
 *  1. every class the suite names produced results;
 *  2. nothing under `.samples.` ran, unless [factoryProduced] says a registered `@Factory` makes
 *     it -- those classes are TestNG input, and several are written to fail, so one running is
 *     both a false failure and a sign the boundary leaked;
 *  3. the set of tests that ran still matches [inventory], with the same statuses and no fewer
 *     invocations of each status. [Outcome] describes the entries.
 *
 * The third is the one that survives a package migration. The first two both read the suite file,
 * so neither can see a class that disappeared from the suite *and* the code in the same edit --
 * which is exactly what a mishandled move looks like.
 *
 * Both list files are guarded from rotting as well. An entry of [knownSilent] that no suite file
 * mentions is dead text, and an entry of [factoryProduced] must sit under `.samples.`, must not be
 * named in the suite, and must keep running.
 *
 * The rules themselves are [problemsIn], a pure function over [Evidence]. This class only gathers
 * the evidence, so `VerifyTestExecutionRulesTest` can put each case to the rules directly.
 */
abstract class VerifyTestExecution : DefaultTask() {

    /** The suite that decides what runs. */
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val suite: RegularFileProperty

    /** `class#method` for every test that ran, one per line. */
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val inventory: RegularFileProperty

    /** Classes the suite names that are known not to run, with a reason each. */
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val knownSilent: RegularFileProperty

    /**
     * Classes under `.samples.` that run because a registered `@Factory` creates them.
     *
     * Optional, and absent means no class is exempt. A second task of this type verifies the memory
     * suite, which no factory feeds, and pointing it at the main suite's list would report all three
     * of those classes as having stopped running. Leaving it out is the stricter reading, not the
     * looser one: with no list, every `.samples.` class that runs is reported.
     */
    @get:InputFile
    @get:Optional
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val factoryProduced: RegularFileProperty

    /**
     * Every suite file that could name a [knownSilent] entry.
     *
     * Optional, and empty means this task does not police that list. `execution-known-silent.txt` is
     * shared: one task verifies `testng.xml` and another verifies `testng-memory.xml`. An entry is a
     * dead name only when NO suite names it, so a task that sees one suite cannot judge the list --
     * it would report every entry of the other suite as dead. Only the task given the whole view
     * judges it.
     */
    @get:InputFiles
    @get:Optional
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mentionedIn: ConfigurableFileCollection

    /** Where the test task wrote its JUnit XML. */
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val results: DirectoryProperty

    /** When true, rewrite [inventory] from this run instead of comparing against it. */
    @get:Internal
    abstract val update: Property<Boolean>

    @TaskAction
    fun verify() {
        val execution = actualExecution()
        val ranNow = execution.outcomes
        val baseline = inventory.get().asFile
        val updating = update.getOrElse(false)
        val previousInventory =
            if (updating) {
                readHandKeptExpectations(baseline.readLines())
            } else {
                readInventory(baseline.name, baseline.readLines())
            }

        val evidence = Evidence(
            declared = declaredClasses(),
            mentioned = if (mentionedIn.isEmpty) null else mentionedClasses(),
            executed = execution.classes,
            ranNow = ranNow,
            forksDisagree = execution.forksDisagree,
            expected = previousInventory,
            silent = knownSilent.entries(),
            byFactory = if (factoryProduced.isPresent) factoryProduced.entries() else emptySet(),
            silentFile = knownSilent.get().asFile.name,
            factoryFile = factoryProduced.orNull?.asFile?.name ?: "execution-factory-produced.txt",
            updatingInventory = updating,
        )

        val problems = if (!updating) problemsIn(evidence) else updateOrFail(evidence) {
            // Sorted, so the file has a stable order and its diff is readable. Without this the
            // order follows the filesystem listing and can change between runs on its own.
            val inventoryToWrite =
                preservePlatformDependentExpectations(ranNow, previousInventory, evidence.osName)
            baseline.writeText(
                inventoryToWrite.entries.sortedBy { it.key }
                    .joinToString("\n", postfix = "\n") { "${it.key}\t${it.value}" }
            )
            logger.lifecycle("Wrote ${ranNow.size} entries to ${baseline.name}. Read the diff before committing it.")
        }
        if (problems.isNotEmpty()) throw GradleException(problems.joinToString("\n\n"))
    }

    /** One entry per line, `#` starts a comment, blank lines are skipped. */
    private fun RegularFileProperty.entries(): Set<String> =
        get().asFile.readLines()
            .map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }.toSortedSet()

    /**
     * Every class name [mentionedIn] holds, comments included. Used only to tell a live entry from a
     * dead one: a commented-out `<class>` still names a class somebody parked on purpose, while a
     * name no suite file holds at all belongs to nothing.
     */
    private fun mentionedClasses(): Set<String> {
        val found = sortedSetOf<String>()
        mentionedIn.files.filter { it.isFile }.forEach { file ->
            found += CLASS_ENTRY.findAll(file.readText()).map { it.groupValues[1] }
        }
        return found
    }

    /**
     * The suite declares a DOCTYPE on testng.org, so it is read as text rather than letting a
     * parser reach for the network. Comments are stripped first: a commented-out `<class>` is not
     * registered, and matching inside one reports a parked class as silently missing.
     */
    private fun declaredClasses(): Set<String> {
        val found = sortedSetOf<String>()
        val seen = mutableSetOf<java.io.File>()
        fun visit(file: java.io.File) {
            val canonical = file.canonicalFile
            if (!seen.add(canonical) || !canonical.isFile) return
            val text = canonical.readText()
                .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
            found += CLASS_ENTRY.findAll(text).map { it.groupValues[1] }
            // A suite pulls in others with <suite-file>. Classes named only in one of those are
            // still part of the run, so they belong under the same check.
            SUITE_FILE.findAll(text).forEach { visit(canonical.parentFile.resolve(it.groupValues[1])) }
        }
        visit(suite.get().asFile)
        return found
    }

    /** Reads every result file of the run, and folds the results into one [Execution]. */
    private fun actualExecution(): Execution {
        val files = results.get().asFile
            .listFiles { f -> f.name.startsWith("TEST-") && f.extension == "xml" }
            ?: emptyArray()
        if (files.isEmpty()) {
            throw GradleException("No test results in ${results.get()}. Run the whole suite, not a --tests subset.")
        }
        return executionOf(files.flatMap { parseTestCases(it.readText()) })
    }

    /**
     * What happened to one test method across all of its invocations: a count for each status.
     *
     * An inventory line writes it as status and count pairs, in the order PASS, SKIP, FAIL. A test
     * with one status keeps the shape it always had, `PASS 3`. A test with more than one status is
     * mixed: `PASS 2 SKIP 1` is a data provider with one row that skips. One folded status hid that
     * row, because `PASS 2 SKIP 1` and `PASS 3` both read `PASS 3`. So a test that started to skip
     * one of its invocations still matched its line.
     *
     * `PASS@Windows|SKIP@!Windows` records a test that passes on Windows and skips elsewhere. It is
     * never mixed, so every invocation of such a test must pass on Windows and skip elsewhere.
     */
    data class Outcome(val counts: Map<String, Int>) {
        constructor(status: String, invocations: Int) : this(mapOf(status to invocations))

        init {
            require(counts.isNotEmpty()) { "an outcome has at least one status" }
            counts.forEach { (status, count) ->
                // A generated count is always one or more. Each status is counted from its
                // first invocation, and only a count that the fork count divides becomes an
                // outcome. So zero or less can only arrive by damage, and this damage switches a
                // rule off rather than tripping it: with a baseline of 0, the comparison "fewer
                // than recorded" is false for every real count, so a lost data-provider row would
                // go unreported for that test forever.
                require(count > 0) { "an outcome runs at least once, got $count" }
                require(status in STATUSES || status == WINDOWS_PASS_OTHER_SKIP) {
                    "unsupported outcome status: $status"
                }
            }
            require(!isPlatformDependent() || counts.size == 1) {
                "a platform-dependent outcome has no other status: $counts"
            }
        }

        /** Every invocation, whatever its status. */
        val invocations: Int get() = counts.values.sum()

        override fun toString() =
            (STATUSES + WINDOWS_PASS_OTHER_SKIP).filter { it in counts }
                .joinToString(" ") { "$it ${counts.getValue(it)}" }

        fun isPlatformDependent(): Boolean = WINDOWS_PASS_OTHER_SKIP in counts

        /** True when the invocations of the test did not all end with the same status. */
        fun isMixed(): Boolean = counts.size > 1

        /**
         * The counts that this outcome expects from a run on [osName]. A platform-dependent outcome
         * expects PASS on Windows and SKIP on any other operating system.
         */
        fun expectedOn(osName: String): Map<String, Int> {
            val count = counts[WINDOWS_PASS_OTHER_SKIP] ?: return counts
            val status = if (osName.startsWith("Windows", ignoreCase = true)) "PASS" else "SKIP"
            return mapOf(status to count)
        }

        /**
         * True when [actual], from a run on [osName], has the statuses that this outcome expects,
         * and no fewer invocations of each. An extra invocation passes, as a new test does. A new
         * status does not: `PASS 2 SKIP 1` against `PASS 3` is a skip with the same total.
         */
        fun accepts(actual: Outcome, osName: String): Boolean {
            val expected = expectedOn(osName)
            return actual.counts.keys == expected.keys &&
                expected.all { (status, count) -> actual.counts.getValue(status) >= count }
        }

        companion object {
            /** The statuses of a result, in the order an inventory line writes them. */
            internal val STATUSES = listOf("PASS", "SKIP", "FAIL")

            fun parse(text: String): Outcome? {
                val parts = text.trim().split(Regex("\\s+"))
                if (parts.size < 2 || parts.size % 2 != 0) return null
                val pairs = parts.chunked(2).map { (status, count) ->
                    status to (count.toIntOrNull() ?: return null)
                }
                // One spelling for each outcome, so a status appears once, and in the order of
                // STATUSES. A line that repeats a status cannot say which count is the real one.
                val statuses = pairs.map { it.first }
                if (statuses.size > 1 && statuses != STATUSES.filter { it in statuses }) return null
                return try {
                    Outcome(pairs.toMap())
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
        }
    }

    private companion object {
        val CLASS_ENTRY = Regex("""<class\s+name="([^"]+)"""")
        val SUITE_FILE = Regex("""<suite-file\s+path="([^"]+)"""")
    }
}

internal data class TestCaseResult(
    val methodName: String,
    val className: String,
    val status: String,
)

internal fun parseTestCases(xml: String): List<TestCaseResult> =
    TEST_CASE.findAll(xml).map { match ->
        val body = match.groupValues[3]
        TestCaseResult(
            methodName = match.groupValues[1].substringBefore('['),
            className = match.groupValues[2],
            status = when {
                body.contains("<failure") || body.contains("<error") -> "FAIL"
                body.contains("<skipped") -> "SKIP"
                else -> "PASS"
            },
        )
    }.toList()

// Captures the body too, so a <skipped/> or <failure> inside can be seen.
private val TEST_CASE = Regex(
    """<testcase\s+name="([^"]*)"\s+classname="([^"]*)"[^>]*?(?:/>|>(.*?)</testcase>)""",
    RegexOption.DOT_MATCHES_ALL,
)

/** What one run of the suite produced, with the results of every fork folded together. */
internal data class Execution(
    /** Classes that produced results. */
    val classes: Set<String>,
    /** `class#method` to what happened to it, for one fork. */
    val outcomes: Map<String, VerifyTestExecution.Outcome>,
    /** `class#method` to its counts over all forks, for each test that the forks disagree on. */
    val forksDisagree: Map<String, String>,
)

/**
 * Folds the results of every fork into one [VerifyTestExecution.Outcome] for each test method.
 *
 * The result does not depend on the order of [results], because the forks finish in any order.
 */
internal fun executionOf(results: List<TestCaseResult>): Execution {
    val classes = sortedSetOf<String>()
    val runs = mutableMapOf<String, MutableMap<String, Int>>()
    results.forEach { testCase ->
        // "method[3](arg)" is invocation 3 of the method. The index and data-provider arguments
        // vary with ordering, so they are folded away -- but the number of invocations with each
        // status is kept, because losing one, or one that starts to skip, is a regression.
        classes += testCase.className
        val key = "${testCase.className}#${testCase.methodName}"
        val counts = runs.getOrPut(key) { mutableMapOf() }
        counts[testCase.status] = (counts[testCase.status] ?: 0) + 1
    }
    // Gradle starts one test fork per two CPUs, and each fork runs the whole suite. So every test
    // runs once per fork, and every raw count is the real count times the fork count. That number
    // changes with the machine: 6 on a 12 CPU laptop, 2 on a CI runner.
    //
    // The fork count is the GCD of all the raw totals, so dividing by it gives the real count on
    // any machine. If the build is ever changed to split classes across forks instead of repeating
    // them, the GCD becomes 1 and this does nothing.
    //
    // The GCD is the fork count only while some test runs once in each fork, as many tests in both
    // suites do. In a suite where every test runs an even number of times, the GCD is too large. A
    // mixed test can then read as forks that disagree.
    val forks = runs.values.map { it.values.sum() }.reduceOrNull(::gcd) ?: 1
    val outcomes = sortedMapOf<String, VerifyTestExecution.Outcome>()
    val forksDisagree = sortedMapOf<String, String>()
    runs.forEach { (name, counts) ->
        // The fork count divides each total, but not always each status. PASS 3 SKIP 1 over two
        // forks is one fork with PASS 2 and one with PASS 1 SKIP 1. Rounding either count would
        // record an outcome that no fork had, so the disagreement is reported instead.
        //
        // A difference that divides evenly goes unseen, because a result file merges the forks and
        // does not say which fork ran a test. PASS 3 in one fork and PASS 1 SKIP 2 in the other
        // fold to PASS 2 SKIP 1. A status that the line does not hold still fails the build,
        // because the fold keeps every status.
        if (counts.values.all { it % forks == 0 }) {
            outcomes[name] = VerifyTestExecution.Outcome(counts.mapValues { it.value / forks })
        } else {
            forksDisagree[name] = "${VerifyTestExecution.Outcome(counts)} over $forks forks"
        }
    }
    return Execution(classes, outcomes, forksDisagree)
}

private tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)

/**
 * Everything the rules read, with no Gradle types in it.
 *
 * The rules decide whether a build passes, and a wrong answer is silent either way: a real defect
 * waved through, or a green branch turned red for nothing. So they live here, apart from the task,
 * where `VerifyTestExecutionRulesTest` can put each case to them directly.
 */
internal data class Evidence(
    /** Classes `testng.xml` names outside a comment. These must run. */
    val declared: Set<String> = emptySet(),
    /**
     * Classes any suite file names, comments included, or null when this task cannot see every
     * suite. Null means it does not judge the known-silent list.
     */
    val mentioned: Set<String>? = null,
    /** Classes that produced results in this run. */
    val executed: Set<String> = emptySet(),
    /** `class#method` to what happened, from this run. */
    val ranNow: Map<String, VerifyTestExecution.Outcome> = emptyMap(),
    /** `class#method` to its counts over all forks, for each test that the forks disagree on. */
    val forksDisagree: Map<String, String> = emptyMap(),
    /**
     * `class#method` to what the inventory records. While the inventory is being rewritten, only
     * the entries that a person keeps: the platform-dependent ones and the mixed ones.
     */
    val expected: Map<String, VerifyTestExecution.Outcome> = emptyMap(),
    /** Entries of the known-silent list. */
    val silent: Set<String> = emptySet(),
    /** Entries of the factory-produced list. */
    val byFactory: Set<String> = emptySet(),
    val silentFile: String = "execution-known-silent.txt",
    val factoryFile: String = "execution-factory-produced.txt",
    /** True while the inventory is being rewritten. */
    val updatingInventory: Boolean = false,
    /** Operating system for platform-dependent inventory outcomes. */
    val osName: String = System.getProperty("os.name"),
)

internal fun preservePlatformDependentExpectations(
    actual: Map<String, VerifyTestExecution.Outcome>,
    expected: Map<String, VerifyTestExecution.Outcome>,
    osName: String,
): Map<String, VerifyTestExecution.Outcome> =
    actual.mapValues { (name, outcome) ->
        val previous = expected[name]
        if (previous?.isPlatformDependent() != true) {
            outcome
        } else {
            check(previous.expectedOn(osName).keys == outcome.counts.keys) {
                "$name expected $WINDOWS_PASS_OTHER_SKIP on $osName, but ran as $outcome"
            }
            VerifyTestExecution.Outcome(WINDOWS_PASS_OTHER_SKIP, outcome.invocations)
        }
    }

/**
 * Reads the entries that a person keeps by hand, for a refresh of the inventory: the
 * platform-dependent ones and the mixed ones.
 *
 * Any other line that does not parse is dropped, so a damaged file can still be rebuilt. A line
 * that looks like a kept entry is refused instead, because dropping it erases the expectation.
 */
internal fun readHandKeptExpectations(lines: List<String>): Map<String, VerifyTestExecution.Outcome> {
    val entries = linkedMapOf<String, MutableList<VerifyTestExecution.Outcome>>()
    lines.forEachIndexed { index, line ->
        val separator = line.indexOf('\t')
        val outcome = if (separator > 0) VerifyTestExecution.Outcome.parse(line.substring(separator + 1)) else null
        if (line.contains(WINDOWS_PASS_OTHER_SKIP)) {
            check(outcome?.isPlatformDependent() == true) {
                "Malformed platform-dependent entry at line ${index + 1}: $line"
            }
        }
        // Punctuation can join two statuses, as in PASS 2,SKIP 1, so a status counts wherever no
        // letter touches it. The count starts after the name and leaves out the platform status.
        val outcomeText = line.trim().split(Regex("\\s+"), limit = 2).getOrElse(1) { "" }
            .replace(WINDOWS_PASS_OTHER_SKIP, "")
        if (STATUS_NAME.findAll(outcomeText).count() > 1) {
            check(outcome?.isMixed() == true) {
                "Malformed mixed entry at line ${index + 1}: $line"
            }
        }
        if (separator <= 0 || outcome == null) return@forEachIndexed
        entries.getOrPut(line.substring(0, separator)) { mutableListOf() } += outcome
    }
    return entries.mapNotNull { (name, outcomes) ->
        val kept = outcomes.firstOrNull { it.isPlatformDependent() || it.isMixed() }
            ?: return@mapNotNull null
        check(outcomes.all { it == kept }) { "Conflicting hand-kept entries for $name" }
        name to kept
    }.toMap()
}

private const val WINDOWS_PASS_OTHER_SKIP = "PASS@Windows|SKIP@!Windows"

/** A status that no letter touches: `PASS 2,SKIP 1` holds two, and `PASSED` holds none. */
private val STATUS_NAME = Regex(
    VerifyTestExecution.Outcome.STATUSES.joinToString("|", "(?<![A-Za-z])(?:", ")(?![A-Za-z])")
)

/**
 * Reads the inventory. Every non-blank line must be `class#method`, a tab, then one or more pairs
 * of a status and a count, as [VerifyTestExecution.Outcome] describes.
 *
 * A line that does not parse is refused, not skipped. Skipping one made the entry look like a test
 * that had never existed, so the rule that reports a lost test could not report it -- and that rule
 * is the only one that survives a package move. A bad merge, or an editor that turns a tab into
 * spaces, would have switched it off in silence.
 */
internal fun readInventory(name: String, lines: List<String>): Map<String, VerifyTestExecution.Outcome> =
    lines.mapIndexedNotNull { index, line ->
        if (line.isBlank()) return@mapIndexedNotNull null
        val outcome = VerifyTestExecution.Outcome.parse(line.substringAfter('\t', ""))
            ?: throw GradleException(
                "Malformed entry at $name:${index + 1}: <$line>\n" +
                    "  Each line is class#method, a tab, then a status and a count, as in\n" +
                    "  org.testng.memory.MemoryLeakTestNg#testMemoryLeak\tPASS 1\n" +
                    "  A mixed outcome has one pair per status, in the order PASS, SKIP, FAIL:\n" +
                    "  class#method\tPASS 2 SKIP 1\n" +
                    "  Rebuild the file with -PupdateExecutionInventory if it was damaged."
            )
        line.substringBefore('\t') to (index + 1 to outcome)
    }.let { entries ->
        // A duplicate key is refused, not resolved. toMap() kept the last value, so a second,
        // lower count for one test quietly became its baseline and hid a later loss to that count.
        val firstLine = mutableMapOf<String, Int>()
        entries.associate { (key, numbered) ->
            val (lineNumber, outcome) = numbered
            firstLine.putIfAbsent(key, lineNumber)?.let { earlier ->
                throw GradleException(
                    "Duplicate entry for $key at $name:$earlier and $name:$lineNumber.\n" +
                        "  Each test appears once. Rebuild the file with -PupdateExecutionInventory."
                )
            }
            key to outcome
        }
    }

/**
 * Rewrites the inventory only when nothing else is wrong.
 *
 * The rules run first and [write] runs only if they find nothing. A run that fails on the suite,
 * the silent list or the factory list must not replace the baseline, or the next run would compare
 * against a file that a broken build wrote. Returns the problems, so the caller still fails on them.
 */
internal fun updateOrFail(e: Evidence, write: () -> Unit): List<String> {
    val problems = problemsIn(e)
    if (problems.isEmpty()) write()
    return problems
}

/** Every problem the evidence holds, one message each. Empty means the build passes. */
internal fun problemsIn(e: Evidence): List<String> {
    val problems = mutableListOf<String>()

    val neverRan = e.declared - e.executed - e.silent
    if (neverRan.isNotEmpty()) {
        problems += "Named in the suite but never ran -- compiled, and invisible:\n  " +
            neverRan.joinToString("\n  ") +
            "\n  Register it so it runs, or add it to ${e.silentFile} with a reason."
    }

    val staleEntries = e.silent intersect e.executed
    if (staleEntries.isNotEmpty()) {
        problems += "Listed in ${e.silentFile} but running now. Delete these entries:\n  " +
            staleEntries.joinToString("\n  ")
    }

    // An entry only ever failed the build when the class it names RAN. So an entry whose class was
    // renamed away matched nothing and was invisible. Two survived a package move and a green
    // merge that way. Comments count as a mention: a commented-out <class> is a decision somebody
    // made, not a dead name.
    if (e.mentioned != null) {
        val forgotten = e.silent - e.mentioned
        if (forgotten.isNotEmpty()) {
            problems += "Listed in ${e.silentFile} but no suite file mentions it:\n  " +
                forgotten.joinToString("\n  ") +
                "\n  The class was renamed or deleted, so the entry guards nothing. Delete it."
        }
    }

    // An entry in the factory list says "a registered @Factory creates this sample". Two halves of
    // that are free to check, and without them one line in the file turns the samples rule off.
    val notASample = e.byFactory.filterNot { it.contains(".samples.") }
    if (notASample.isNotEmpty()) {
        problems += "Listed in ${e.factoryFile} but not under .samples.:\n  " +
            notASample.joinToString("\n  ") +
            "\n  This list exempts samples. A class outside .samples. needs no exemption."
    }
    // A sample a factory produces is never named in the suite. One that is named is a root test
    // under .samples. -- the leak the samples rule exists to catch, endorsed by the exemption.
    val exemptAndDeclared = e.byFactory intersect e.declared
    if (exemptAndDeclared.isNotEmpty()) {
        problems += "Listed in ${e.factoryFile} AND named in the suite:\n  " +
            exemptAndDeclared.joinToString("\n  ") +
            "\n  The suite runs it as a root test, so no @Factory is what makes it run."
    }

    val samplesThatRan = e.executed.filter { it.contains(".samples.") } - e.byFactory
    if (samplesThatRan.isNotEmpty()) {
        problems += "Ran but lives under .samples. -- these are TestNG input:\n  " +
            samplesThatRan.joinToString("\n  ") +
            "\n  Move it out of .samples., or add it to ${e.factoryFile} " +
            "if a registered @Factory creates it."
    }

    // An entry that stops running is as wrong as one that should not run. The factory that fed it
    // has gone, or the class has, and the list would go on claiming otherwise.
    val silentFactoryEntries = e.byFactory - e.executed
    if (silentFactoryEntries.isNotEmpty()) {
        problems += "Listed in ${e.factoryFile} but no longer running:\n  " +
            silentFactoryEntries.joinToString("\n  ") +
            "\n  The @Factory that created it is gone, or the class is."
    }

    // Each fork runs the whole suite, so the forks give a test that is not flaky the same outcome.
    // A test they disagree on has no single outcome to compare or to write. This holds in both
    // modes: a refresh that rounded the counts would write an outcome that no fork had.
    if (e.forksDisagree.isNotEmpty()) {
        problems += "The forks disagree on the outcome of these tests:\n  " +
            e.forksDisagree.entries.sortedBy { it.key }
                .joinToString("\n  ") { (name, counts) -> "$name: $counts" } +
            "\n  Each fork runs the whole suite. A test with another outcome in one fork is flaky."
    }

    if (e.updatingInventory) {
        // A person writes the platform-dependent and mixed lines, so a refresh does not drop one
        // whose test has gone. Only a person can say whether the test or the line is wrong.
        val missingContracts =
            e.expected.filterValues { it.isPlatformDependent() || it.isMixed() }.keys -
                e.ranNow.keys - e.forksDisagree.keys
        if (missingContracts.isNotEmpty()) {
            problems += "Expectations kept by hand have no test result:\n  " +
                missingContracts.sorted().joinToString("\n  ") +
                "\n  Restore the tests, or remove their expectations from the inventory explicitly."
        }
        // A refresh writes what ran, but it does not write or change a mixed outcome on its own.
        // A partial skip that a refresh wrote would become the baseline, and nobody would have
        // said why the skip is expected. So a person writes each mixed line, and a refresh keeps
        // it only while the run matches it exactly. The rule above reports a mixed line whose test
        // has gone, because a refresh has no outcome to write for it.
        val mixed = (e.expected.filterValues { it.isMixed() }.keys +
            e.ranNow.filterValues { it.isMixed() }.keys)
            .filter { it in e.ranNow && e.expected[it] != e.ranNow[it] }
        if (mixed.isNotEmpty()) {
            problems += "A refresh does not write a mixed outcome, and these do not match " +
                "the inventory:\n  " +
                mixed.sorted().joinToString("\n  ") { name ->
                    "$name: ran ${e.ranNow[name]}, kept by hand: ${e.expected[name] ?: "nothing"}"
                } +
                "\n  If the run is correct, write its outcome in the inventory by hand, " +
                "then refresh again."
        }
        return problems
    }

    // Only losses and regressions fail. A test that is new here is not a defect: it arrives from
    // master as often as from a branch, it is visible in the diff either way, and failing on it
    // would make every pull request red the moment master gained a test.
    val gone = e.expected.keys - e.ranNow.keys - e.forksDisagree.keys
    // Any status change is flagged, not only a worsening one: a skip that starts passing is good
    // news, but it still means the recorded outcome is stale. Each status is compared on its own,
    // so one skip among passing invocations is a change even when the total stays the same.
    val changed = e.expected.filter { (name, was) ->
        val now = e.ranNow[name] ?: return@filter false
        !was.accepts(now, e.osName)
    }

    if (gone.isNotEmpty()) {
        problems += "These tests no longer run:\n  " + gone.sorted().joinToString("\n  ") +
            "\n  A move that drops a class from both the suite and the code looks exactly like this."
    }
    if (changed.isNotEmpty()) {
        problems += "These tests no longer match their recorded outcome:\n" +
            changed.entries.sortedBy { it.key }.joinToString("\n") { (name, was) ->
                "  $name: was ${was}, now ${e.ranNow[name]}"
            } +
            "\n  If that is intended, rerun with -PupdateExecutionInventory and commit the diff." +
            if (changed.any { (name, was) -> was.isMixed() || e.ranNow.getValue(name).isMixed() }) {
                "\n  A refresh does not write a mixed outcome. " +
                    "Write the line of a mixed test by hand."
            } else {
                ""
            }
    }
    return problems
}
