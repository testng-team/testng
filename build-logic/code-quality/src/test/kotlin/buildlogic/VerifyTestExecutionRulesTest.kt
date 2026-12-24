package buildlogic

import buildlogic.VerifyTestExecution.Outcome
import buildlogic.TestCaseResult
import buildlogic.readHandKeptExpectations
import org.testng.annotations.Test

/**
 * Tests the rules [problemsIn] applies.
 *
 * These rules decide whether a build passes, and a wrong answer is silent both ways. A real defect
 * is waved through, or a green branch turns red for nothing. The `knownSilent` list already proved
 * the first half: an entry only ever failed the build when the class it names RAN, so two entries
 * whose classes were renamed away sat in the file through a green merge and nobody saw them.
 *
 * So the cases that must be REJECTED come first in each block. An accepted case is the one anybody
 * would write anyway.
 */
class VerifyTestExecutionRulesTest {

    private fun problems(e: Evidence) = problemsIn(e)

    private fun assertNoProblem(e: Evidence) {
        val found = problems(e)
        assert(found.isEmpty()) { "expected no problem, got:\n${found.joinToString("\n")}" }
    }

    private fun assertProblem(e: Evidence, holds: String) {
        val found = problems(e)
        assert(found.any { it.contains(holds) }) {
            "expected a problem holding <$holds>, got:\n${found.joinToString("\n") { "  $it" }}"
        }
    }

    // --- the samples boundary, and the exemption that opens it ------------------------------------

    @Test(description = "a sample that ran with no exemption is a leak")
    fun aSampleThatRanIsReported() {
        assertProblem(
            Evidence(executed = setOf("org.testng.factory.samples.Leaked")),
            "Ran but lives under .samples.",
        )
    }

    @Test(description = "the exemption is what lets a factory-produced sample run")
    fun anExemptSampleMayRun() {
        assertNoProblem(
            Evidence(
                executed = setOf("org.testng.factory.samples.FactoryTest2"),
                byFactory = setOf("org.testng.factory.samples.FactoryTest2"),
            )
        )
    }

    @Test(description = "an exemption the suite also names is the leak it was meant to catch")
    fun anExemptSampleTheSuiteNamesIsReported() {
        assertProblem(
            Evidence(
                declared = setOf("org.testng.factory.samples.FactoryTest2"),
                executed = setOf("org.testng.factory.samples.FactoryTest2"),
                byFactory = setOf("org.testng.factory.samples.FactoryTest2"),
            ),
            "AND named in the suite",
        )
    }

    @Test(description = "a class outside samples needs no exemption, so listing one is a mistake")
    fun anExemptionOutsideSamplesIsReported() {
        assertProblem(
            Evidence(
                executed = setOf("org.testng.factory.FactoryTest"),
                byFactory = setOf("org.testng.factory.FactoryTest"),
            ),
            "but not under .samples.",
        )
    }

    @Test(description = "an exemption that stops running means the factory or the class has gone")
    fun anExemptionThatStoppedRunningIsReported() {
        assertProblem(
            Evidence(byFactory = setOf("org.testng.factory.samples.FactoryTest2")),
            "but no longer running",
        )
    }

    @Test(description = "the exemption covers the class it names, not its neighbours")
    fun anExemptionDoesNotCoverAnotherSample() {
        assertProblem(
            Evidence(
                executed = setOf(
                    "org.testng.factory.samples.FactoryTest2",
                    "org.testng.factory.samples.Leaked",
                ),
                byFactory = setOf("org.testng.factory.samples.FactoryTest2"),
            ),
            "org.testng.factory.samples.Leaked",
        )
    }

    @Test(description = "a name that only starts like an exemption is a different class")
    fun aLongerNameIsNotExempt() {
        assertProblem(
            Evidence(
                executed = setOf("org.testng.factory.samples.FactoryTest22"),
                byFactory = setOf("org.testng.factory.samples.FactoryTest2"),
            ),
            "org.testng.factory.samples.FactoryTest22",
        )
    }

    // --- the known-silent list ---------------------------------------------------------------------

    @Test(description = "a declared class that never ran is the GitHub issue #1362 failure mode")
    fun aDeclaredClassThatNeverRanIsReported() {
        assertProblem(
            Evidence(declared = setOf("test.Parked"), mentioned = setOf("test.Parked")),
            "Named in the suite but never ran",
        )
    }

    @Test(description = "an entry excuses a declared class that does not run")
    fun anEntryExcusesADeclaredClass() {
        assertNoProblem(
            Evidence(
                declared = setOf("test.Parked"),
                mentioned = setOf("test.Parked"),
                silent = setOf("test.Parked"),
            )
        )
    }

    @Test(description = "an entry whose class runs again is stale")
    fun anEntryThatRunsAgainIsReported() {
        assertProblem(
            Evidence(
                declared = setOf("test.Woken"),
                mentioned = setOf("test.Woken"),
                executed = setOf("test.Woken"),
                silent = setOf("test.Woken"),
            ),
            "but running now",
        )
    }

    @Test(description = "an entry no suite file mentions is dead text")
    fun anEntryNoSuiteMentionsIsReported() {
        assertProblem(
            Evidence(
                mentioned = setOf("test.dependent.SomeOtherTest"),
                silent = setOf("test.dependent.MissingGroupTest"),
            ),
            "but no suite file mentions it",
        )
    }

    @Test(description = "a task that cannot see every suite does not judge the shared list")
    fun aPartialViewDoesNotJudgeTheList() {
        // execution-known-silent.txt is shared by the task that verifies testng.xml and the one
        // that verifies testng-memory.xml. The memory task sees one suite, which names none of the
        // entries. Judging the list from that view reports every entry of the other suite as dead.
        assertNoProblem(Evidence(silent = setOf("test.jar.JarTest"), mentioned = null))
    }

    @Test(description = "a commented-out class is still a mention, so its entry stands")
    fun aCommentedOutClassKeepsItsEntry() {
        // declared strips comments; mentioned does not. A parked class appears only in mentioned.
        assertNoProblem(
            Evidence(mentioned = setOf("test.jar.JarTest"), silent = setOf("test.jar.JarTest"))
        )
    }

    // --- the inventory ------------------------------------------------------------------------------

    @Test(description = "a test that stops running fails, however it stopped")
    fun aTestThatStoppedRunningIsReported() {
        assertProblem(
            Evidence(expected = mapOf("test.A#one" to Outcome("PASS", 1))),
            "These tests no longer run",
        )
    }

    @Test(description = "a status change fails, even a change for the better")
    fun aStatusChangeIsReported() {
        assertProblem(
            Evidence(
                ranNow = mapOf("test.A#one" to Outcome("SKIP", 1)),
                expected = mapOf("test.A#one" to Outcome("PASS", 1)),
            ),
            "no longer match their recorded outcome",
        )
    }

    @Test(description = "a junction test must pass on Windows and skip elsewhere")
    fun platformDependentStatusMatchesItsOperatingSystem() {
        val expected = Outcome("PASS@Windows|SKIP@!Windows", 1)
        assert(expected.accepts(Outcome("PASS", 1), "Windows 11")) { "Windows pass was rejected" }
        assert(!expected.accepts(Outcome("SKIP", 1), "Windows 11")) { "Windows skip was accepted" }
        assert(expected.accepts(Outcome("SKIP", 1), "Linux")) { "Linux skip was rejected" }
        assert(!expected.accepts(Outcome("PASS", 1), "Linux")) { "Linux pass was accepted" }
        assert(expected.accepts(Outcome("SKIP", 1), "Mac OS X")) { "macOS skip was rejected" }
        assert(!expected.accepts(Outcome("PASS", 1), "Mac OS X")) { "macOS pass was accepted" }
        assert(!expected.accepts(Outcome("FAIL", 1), "Windows 11")) { "Windows failure was accepted" }
    }

    @Test(description = "a test that needs a right of the account can skip on Windows, and must skip elsewhere")
    fun platformDependentStatusCanSkipOnWindows() {
        val expected = Outcome.parse("PASS@Windows|SKIP 3") ?: error("the outcome was not parsed")
        assert(expected.toString() == "PASS@Windows|SKIP 3") { "written as $expected" }
        assert(expected.accepts(Outcome("PASS", 3), "Windows 11")) { "Windows pass was rejected" }
        assert(expected.accepts(Outcome("SKIP", 3), "Windows 11")) { "Windows skip was rejected" }
        assert(!expected.accepts(Outcome("SKIP", 2), "Windows 11")) { "a lost invocation was accepted" }
        assert(!expected.accepts(Outcome(mapOf("PASS" to 2, "SKIP" to 1)), "Windows 11")) {
            "a mixed outcome was accepted"
        }
        assert(!expected.accepts(Outcome("FAIL", 3), "Windows 11")) { "Windows failure was accepted" }
        assert(expected.accepts(Outcome("SKIP", 3), "Linux")) { "Linux skip was rejected" }
        assert(!expected.accepts(Outcome("PASS", 3), "Linux")) { "Linux pass was accepted" }

        val name = "test.A#root"
        for ((osName, status) in listOf("Windows 11" to "PASS", "Windows 11" to "SKIP", "Linux" to "SKIP")) {
            val regenerated = preservePlatformDependentExpectations(
                mapOf(name to Outcome(status, 4)),
                handKept("$name\tPASS@Windows|SKIP 3"),
                osName,
            )
            assert(regenerated[name] == Outcome("PASS@Windows|SKIP", 4)) {
                "regeneration with $status on $osName lost the platform expectation: $regenerated"
            }
        }
    }

    @Test(description = "inventory rules compare platform outcomes using the evidence operating system")
    fun inventoryRulesUseTheEvidenceOperatingSystem() {
        val name = "test.A#junction"
        val expected = mapOf(name to Outcome("PASS@Windows|SKIP@!Windows", 1))
        for ((osName, correct, incorrect) in listOf(
            Triple("Windows 11", "PASS", "SKIP"),
            Triple("Linux", "SKIP", "PASS"),
            Triple("Mac OS X", "SKIP", "PASS"),
        )) {
            assertNoProblem(Evidence(expected = expected, ranNow = mapOf(name to Outcome(correct, 1)), osName = osName))
            assertProblem(
                Evidence(expected = expected, ranNow = mapOf(name to Outcome(incorrect, 1)), osName = osName),
                name,
            )
        }
    }

    @Test(description = "inventory regeneration keeps platform-dependent outcomes")
    fun inventoryRegenerationPreservesPlatformExpectation() {
        val name = "test.A#junction"
        val previous = Outcome("PASS@Windows|SKIP@!Windows", 1)
        val regeneratedOnWindows = preservePlatformDependentExpectations(
            mapOf(name to Outcome("PASS", 2)),
            mapOf(name to previous),
            "Windows 11",
        )
        val regeneratedElsewhere = preservePlatformDependentExpectations(
            mapOf(name to Outcome("SKIP", 2)),
            mapOf(name to previous),
            "Linux",
        )
        assert(regeneratedOnWindows[name] == Outcome("PASS@Windows|SKIP@!Windows", 2)) {
            "Windows regeneration lost the platform expectation: $regeneratedOnWindows"
        }
        assert(regeneratedElsewhere[name] == Outcome("PASS@Windows|SKIP@!Windows", 2)) {
            "non-Windows regeneration lost the platform expectation: $regeneratedElsewhere"
        }
    }

    // A refresh reads the inventory as strictly as a verification does. It cannot tell which damaged
    // line held an outcome that a person wrote, so it refuses every damaged line, and a person
    // repairs it.

    private fun handKept(vararg lines: String) =
        readHandKeptExpectations("execution-inventory.txt", lines.toList())

    private fun refusedByARefresh(vararg lines: String): String {
        try {
            handKept(*lines)
        } catch (e: Exception) {
            return e.message ?: ""
        }
        throw AssertionError("expected a refresh to refuse ${lines.toList()}")
    }

    @Test(description = "regeneration reads the platform expectations of a sound inventory")
    fun platformExpectationsAreReadForARegeneration() {
        val name = "test.A#junction"
        val expected = handKept("test.B#ordinary\tPASS 1", "$name\tPASS@Windows|SKIP@!Windows 1")
        assert(expected == mapOf(name to Outcome("PASS@Windows|SKIP@!Windows", 1))) {
            "read unexpected platform expectations: $expected"
        }
    }

    @Test(description = "regeneration refuses a malformed line, also one that no kept entry is near")
    fun anUnrelatedMalformedLineStopsARegeneration() {
        val message = refusedByARefresh(
            "test.B#ordinary\tPASS 1",
            "malformed inventory line",
            "test.A#junction\tPASS@Windows|SKIP@!Windows 1",
        )
        for (part in listOf(":2", "malformed inventory line", "by hand")) {
            assert(message.contains(part)) { "expected <$part> in the refusal, got: $message" }
        }
    }

    @Test(description = "regeneration refuses a duplicate line, also an identical one")
    fun aDuplicatePlatformLineStopsARegeneration() {
        val line = "test.A#junction\tPASS@Windows|SKIP@!Windows 1"
        val message = refusedByARefresh(line, line)
        assert(message.contains("Duplicate entry for test.A#junction")) {
            "expected the duplicate to be named, got: $message"
        }
    }

    @Test(description = "regeneration refuses conflicting platform expectations")
    fun conflictingPlatformExpectationsCannotBeRepairedSilently() {
        val name = "test.A#junction"
        for (lines in listOf(
            listOf("$name\tPASS@Windows|SKIP@!Windows 1", "$name\tPASS@Windows|SKIP@!Windows 2"),
            listOf("$name\tPASS 1", "$name\tPASS@Windows|SKIP@!Windows 1"),
            listOf("$name\tPASS@Windows|SKIP@!Windows 1", "$name\tSKIP 1"),
        )) {
            assert(runCatching { handKept(*lines.toTypedArray()) }.isFailure) {
                "conflicting expectations were accepted: $lines"
            }
        }
    }

    @Test(description = "regeneration refuses a malformed platform expectation")
    fun malformedPlatformCountCannotEraseTheExpectation() {
        for (count in listOf("0", "no-count", "")) {
            val line = "test.A#junction\tPASS@Windows|SKIP@!Windows $count"
            assert(runCatching { handKept(line) }.isFailure) {
                "malformed platform expectation was accepted: $line"
            }
        }
    }

    @Test(description = "inventory regeneration refuses a result contrary to its platform expectation")
    fun inventoryRegenerationRejectsUnexpectedPlatformResult() {
        val name = "test.A#junction"
        val result = runCatching {
            preservePlatformDependentExpectations(
                mapOf(name to Outcome("SKIP", 1)),
                mapOf(name to Outcome("PASS@Windows|SKIP@!Windows", 1)),
                "Windows 11",
            )
        }.exceptionOrNull()
        assert(result is IllegalStateException) {
            "Windows regeneration accepted an unexpected skip: $result"
        }
    }

    @Test(description = "regeneration does not erase a missing platform-dependent expectation")
    fun inventoryRegenerationRejectsMissingPlatformExpectation() {
        val name = "test.A#junction"
        var written = false
        val problems = updateOrFail(
            Evidence(
                expected = mapOf(name to Outcome("PASS@Windows|SKIP@!Windows", 1)),
                updatingInventory = true,
                osName = "Windows 11",
            )
        ) { written = true }
        assert(problems.any { it.contains(name) }) { "missing expectation was not reported: $problems" }
        assert(!written) { "the inventory was rewritten despite the missing expectation" }
    }

    @Test(description = "a lost invocation fails, which is how a dropped data provider row shows")
    fun aLostInvocationIsReported() {
        assertProblem(
            Evidence(
                ranNow = mapOf("test.A#one" to Outcome("PASS", 2)),
                expected = mapOf("test.A#one" to Outcome("PASS", 3)),
            ),
            "no longer match their recorded outcome",
        )
    }

    @Test(description = "a new test is not a defect: it arrives from master as often as a branch")
    fun aNewTestIsAccepted() {
        assertNoProblem(Evidence(ranNow = mapOf("test.New#one" to Outcome("PASS", 1))))
    }

    @Test(description = "an extra invocation is accepted, which the inventory rule states")
    fun anExtraInvocationIsAccepted() {
        assertNoProblem(
            Evidence(
                ranNow = mapOf("test.A#one" to Outcome("PASS", 4)),
                expected = mapOf("test.A#one" to Outcome("PASS", 3)),
            )
        )
    }

    @Test(description = "rewriting the inventory has nothing to compare, so those rules stand down")
    fun rewritingTheInventorySkipsTheComparison() {
        assertNoProblem(
            Evidence(
                expected = mapOf("test.Gone#one" to Outcome("PASS", 1)),
                updatingInventory = true,
            )
        )
    }

    @Test(description = "rewriting the inventory does not stand the samples rule down")
    fun rewritingTheInventoryKeepsTheSamplesRule() {
        assertProblem(
            Evidence(
                executed = setOf("org.testng.factory.samples.Leaked"),
                updatingInventory = true,
            ),
            "Ran but lives under .samples.",
        )
    }

    // --- mixed outcomes ---------------------------------------------------------------------------
    //
    // The statuses of a test used to be folded into one: FAIL if any invocation failed, SKIP if all
    // of them skipped, PASS otherwise. So PASS 2 SKIP 1 read as PASS 3, and a test that started to
    // skip one of its invocations still matched its line. Each status now has its own count.

    private fun outcome(vararg counts: Pair<String, Int>) = Outcome(mapOf(*counts))

    @Test(description = "a new skip is reported even when the total stays the same")
    fun aNewSkipWithTheSameTotalIsReported() {
        val evidence = Evidence(
            ranNow = mapOf("test.A#rows" to outcome("PASS" to 2, "SKIP" to 1)),
            expected = mapOf("test.A#rows" to Outcome("PASS", 3)),
        )
        assertProblem(evidence, "test.A#rows: was PASS 3, now PASS 2 SKIP 1")
        // A refresh refuses this outcome, so the message says how to record it instead.
        assertProblem(evidence, "Write the line of a mixed test by hand.")
        val unmixed = problems(evidence.copy(ranNow = mapOf("test.A#rows" to Outcome("SKIP", 3))))
        assert(unmixed.none { it.contains("by hand") }) {
            "a change with no mixed outcome got the hint: $unmixed"
        }
    }

    @Test(description = "a status that appears, goes or shrinks is a change, whatever the total")
    fun eachStatusIsComparedOnItsOwn() {
        val name = "test.A#rows"
        val mixed = outcome("PASS" to 2, "SKIP" to 1)
        for ((was, now) in listOf(
            Outcome("PASS", 3) to outcome("PASS" to 3, "SKIP" to 1),
            Outcome("PASS", 2) to outcome("PASS" to 1, "FAIL" to 1),
            Outcome("SKIP", 2) to outcome("PASS" to 1, "SKIP" to 1),
            mixed to outcome("PASS" to 1, "SKIP" to 2),
            mixed to Outcome("PASS", 3),
            mixed to Outcome("SKIP", 3),
            mixed to Outcome("PASS", 2),
            mixed to outcome("PASS" to 2, "SKIP" to 1, "FAIL" to 1),
        )) {
            assertProblem(
                Evidence(ranNow = mapOf(name to now), expected = mapOf(name to was)),
                "$name: was $was, now $now",
            )
        }
    }

    @Test(description = "a matching mixed outcome passes, and so does an extra invocation")
    fun aRecordedMixedOutcomeIsAccepted() {
        val name = "test.A#rows"
        val was = outcome("PASS" to 2, "SKIP" to 1)
        // An extra invocation is accepted whatever its status, as a new test is. A refresh does
        // not write it, so the line still needs a person to change it.
        val extra = listOf(outcome("PASS" to 3, "SKIP" to 1), outcome("PASS" to 2, "SKIP" to 2))
        for (now in listOf(was) + extra) {
            assertNoProblem(Evidence(ranNow = mapOf(name to now), expected = mapOf(name to was)))
        }
    }

    @Test(description = "a platform expectation rejects a partial skip on any operating system")
    fun aPlatformExpectationRejectsAMixedResult() {
        val name = "test.A#junction"
        val partial = mapOf(name to outcome("PASS" to 1, "SKIP" to 1))
        // With a count of 1, the run has every invocation the line asks for, and one extra.
        for (count in listOf(1, 2)) {
            val expected = mapOf(name to Outcome("PASS@Windows|SKIP@!Windows", count))
            for (osName in listOf("Windows 11", "Linux", "Mac OS X")) {
                assertProblem(
                    Evidence(expected = expected, ranNow = partial, osName = osName),
                    "$name: was PASS@Windows|SKIP@!Windows $count, now PASS 1 SKIP 1",
                )
            }
        }
    }

    // --- comparing the results of the forks -----------------------------------------------------

    private fun result(test: String, status: String) =
        TestCaseResult(test.substringAfter('#'), test.substringBefore('#'), status)

    private fun results(test: String, vararg statuses: String) = statuses.map { result(test, it) }

    @Test(description = "PASS+PASS, PASS+SKIP, SKIP+SKIP and PASS+FAIL give four outcomes")
    fun twoInvocationsKeepTheirStatusesApart() {
        val execution = executionOf(
            mapOf(
                "1" to results("test.A#passPass", "PASS", "PASS") +
                    results("test.A#passSkip", "PASS", "SKIP") +
                    results("test.A#skipSkip", "SKIP", "SKIP") +
                    results("test.A#passFail", "PASS", "FAIL")
            )
        )
        assert(
            execution.outcomes ==
                mapOf(
                    "test.A#passPass" to Outcome("PASS", 2),
                    "test.A#passSkip" to outcome("PASS" to 1, "SKIP" to 1),
                    "test.A#skipSkip" to Outcome("SKIP", 2),
                    "test.A#passFail" to outcome("PASS" to 1, "FAIL" to 1),
                )
        ) { "gave the wrong outcomes: ${execution.outcomes}" }
        assert(execution.forksDisagree.isEmpty()) {
            "found a disagreement in one fork: ${execution.forksDisagree}"
        }
    }

    @Test(description = "the fork count and the order of the results do not change the outcomes")
    fun theForkCountAndTheOrderDoNotChangeTheOutcomes() {
        val ran = results("test.A#rows", "PASS", "SKIP", "PASS") + results("test.B#skipped", "SKIP")
        val expected = executionOf(mapOf("1" to ran))
        assert(
            expected.outcomes == mapOf(
                "test.A#rows" to outcome("PASS" to 2, "SKIP" to 1),
                "test.B#skipped" to Outcome("SKIP", 1),
            )
        ) { "gave the wrong outcomes: ${expected.outcomes}" }
        val orders = listOf(ran, ran.reversed(), ran.sortedBy { it.status })
        for (forks in 2..4) {
            // Each fork runs the tests in another order, as forks do.
            val execution = executionOf((1..forks).associate { "$it" to orders[it % orders.size] })
            assert(execution == expected) {
                "$forks forks gave $execution, one fork gave $expected"
            }
        }
    }

    @Test(description = "forks that disagree on a test are reported, not merged, in both modes")
    fun forksThatDisagreeAreReported() {
        // Two forks. Both pass test.A#once. One passes test.A#rows, and the other skips it.
        val execution = executionOf(
            mapOf(
                "1" to results("test.A#once", "PASS") + results("test.A#rows", "PASS"),
                "2" to results("test.A#once", "PASS") + results("test.A#rows", "SKIP"),
            )
        )
        assert(execution.outcomes == mapOf("test.A#once" to Outcome("PASS", 1))) {
            "kept an outcome that a fork did not have: ${execution.outcomes}"
        }
        val disagreement = "test.A#rows: PASS 1 in fork 1, SKIP 1 in fork 2"
        val reported = execution.forksDisagree.entries.joinToString { "${it.key}: ${it.value}" }
        assert(reported == disagreement) { "did not report the disagreement: $reported" }
        val evidence = Evidence(
            ranNow = execution.outcomes,
            forksDisagree = execution.forksDisagree,
            expected = mapOf(
                "test.A#once" to Outcome("PASS", 1),
                "test.A#rows" to Outcome("PASS", 1),
            ),
        )
        // One problem, so the test is not also reported as one that no longer runs.
        val found = problems(evidence)
        assert(found.size == 1 && found.single().contains(disagreement)) {
            "expected the disagreement alone, got:\n${found.joinToString("\n")}"
        }
        var written = false
        val refresh = updateOrFail(evidence.copy(expected = emptyMap(), updatingInventory = true)) {
            written = true
        }
        assert(refresh.any { it.contains(disagreement) }) { "refresh: $refresh" }
        assert(!written) { "the refresh wrote an outcome that a fork did not have" }
    }

    @Test(description = "forks with other counts are reported, also when the totals divide evenly")
    fun forksWithOtherCountsAndEvenTotalsAreReported() {
        // Two forks, and two tests whose totals are also the totals of two forks that agree.
        // test.A#count runs 3 times in one fork and once in the other: PASS 4 is also PASS 2 twice.
        // test.A#rows has PASS 4 SKIP 2 in total, which is also PASS 2 SKIP 1 twice. Only the
        // fork that ran each invocation tells the two cases apart.
        val execution = executionOf(
            mapOf(
                "1" to results("test.A#once", "PASS") +
                    results("test.A#count", "PASS", "PASS", "PASS") +
                    results("test.A#rows", "PASS", "PASS", "PASS"),
                "2" to results("test.A#once", "PASS") +
                    results("test.A#count", "PASS") +
                    results("test.A#rows", "PASS", "SKIP", "SKIP"),
            )
        )
        assert(execution.outcomes == mapOf("test.A#once" to Outcome("PASS", 1))) {
            "kept an outcome that a fork did not have: ${execution.outcomes}"
        }
        assert(
            execution.forksDisagree == mapOf(
                "test.A#count" to "PASS 3 in fork 1, PASS 1 in fork 2",
                "test.A#rows" to "PASS 3 in fork 1, PASS 1 SKIP 2 in fork 2",
            )
        ) { "did not report the disagreements: ${execution.forksDisagree}" }
        // The inventory holds the outcomes that the totals divided by two give. A fork had neither.
        val found = problems(
            Evidence(
                ranNow = execution.outcomes,
                forksDisagree = execution.forksDisagree,
                expected = mapOf(
                    "test.A#once" to Outcome("PASS", 1),
                    "test.A#count" to Outcome("PASS", 2),
                    "test.A#rows" to outcome("PASS" to 2, "SKIP" to 1),
                ),
            )
        )
        assert(
            found.size == 1 &&
                found.single().contains("test.A#count: PASS 3 in fork 1, PASS 1 in fork 2") &&
                found.single().contains("test.A#rows: PASS 3 in fork 1, PASS 1 SKIP 2 in fork 2")
        ) { "expected the two disagreements alone, got:\n${found.joinToString("\n")}" }
    }

    @Test(description = "a test that one fork does not run is a disagreement")
    fun aTestThatOneForkDoesNotRunIsReported() {
        val execution = executionOf(
            mapOf(
                "10" to results("test.A#once", "PASS"),
                "2" to results("test.A#once", "PASS") + results("test.A#rows", "PASS"),
            )
        )
        assert(execution.outcomes == mapOf("test.A#once" to Outcome("PASS", 1))) {
            "kept an outcome that a fork did not have: ${execution.outcomes}"
        }
        // Fork 2 comes before fork 10.
        val reported = execution.forksDisagree
        assert(reported == mapOf("test.A#rows" to "PASS 1 in fork 2, nothing in fork 10")) {
            "did not report the disagreement: $reported"
        }
    }

    // --- reading the inventory ----------------------------------------------------------------------
    //
    // A line that does not parse used to be dropped in silence. The entry then looked like a test
    // that never existed, so the rule above could not report its loss. That is the one rule the
    // class doc calls "the one that survives a package migration", switched off by a bad merge or
    // by an editor that turned a tab into spaces.

    private fun refused(vararg lines: String): String {
        try {
            readInventory("execution-inventory.txt", lines.toList())
        } catch (e: Exception) {
            return e.message ?: ""
        }
        throw AssertionError("expected a refusal for ${lines.toList()}")
    }

    @Test(description = "a line with no tab is refused, and the message says which line")
    fun aLineWithNoTabIsRefused() {
        val message = refused("test.A#one\tPASS 1", "test.B#two PASS 1")
        assert(message.contains(":2")) { "expected the line number, got: $message" }
        assert(message.contains("test.B#two")) { "expected the line text, got: $message" }
    }

    @Test(description = "a tab with no count is refused")
    fun aStatusWithNoCountIsRefused() {
        refused("test.A#one\tPASS")
    }

    @Test(description = "a count that is not a number is refused")
    fun aCountThatIsNotANumberIsRefused() {
        refused("test.A#one\tPASS many")
    }

    @Test(description = "extra fields are refused, because the shape is not the one that was written")
    fun extraFieldsAreRefused() {
        refused("test.A#one\tPASS 1 2")
    }

    @Test(description = "an empty outcome is refused")
    fun anEmptyOutcomeIsRefused() {
        refused("test.A#one\t")
    }

    @Test(description = "a well-formed file is read, and blank lines are skipped")
    fun aWellFormedFileIsRead() {
        val read = readInventory(
            "execution-inventory.txt",
            listOf(
                "test.A#one\tPASS 1",
                "test.B#two\tPASS@Windows|SKIP@!Windows 1",
                "",
                "test.C#three\tSKIP 3",
                "   ",
            ),
        )
        assert(
            read ==
                mapOf(
                    "test.A#one" to Outcome("PASS", 1),
                    "test.B#two" to Outcome("PASS@Windows|SKIP@!Windows", 1),
                    "test.C#three" to Outcome("SKIP", 3),
                )
        ) {
            "read the wrong thing: $read"
        }
    }

    @Test(description = "an unqualified platform-dependent status is refused")
    fun anUnqualifiedPassOrSkipStatusIsRefused() {
        refused("test.A#one\tPASS|SKIP 1")
    }

    @Test(description = "a mixed line is read, and written back the same way")
    fun aMixedLineIsRead() {
        val read = readInventory(
            "execution-inventory.txt",
            listOf("test.A#rows\tPASS 2 SKIP 1", "test.B#rows\tPASS 1 SKIP 1 FAIL 1"),
        )
        assert(
            read ==
                mapOf(
                    "test.A#rows" to outcome("PASS" to 2, "SKIP" to 1),
                    "test.B#rows" to outcome("PASS" to 1, "SKIP" to 1, "FAIL" to 1),
                )
        ) { "read the wrong thing: $read" }
        // Built in another order, an outcome is still written in the order PASS, SKIP, FAIL.
        val reordered = outcome("SKIP" to 1, "PASS" to 2).toString()
        assert(reordered == "PASS 2 SKIP 1") { "wrote the statuses out of order: $reordered" }
    }

    @Test(description = "a mixed line has each status once, in the order PASS, SKIP, FAIL")
    fun aMixedLineInAnotherShapeIsRefused() {
        for (text in listOf(
            "SKIP 1 PASS 2",
            "PASS 1 PASS 2",
            "PASS 2 SKIP",
            "PASS 2 SKIP 0",
            "PASS 2 SKIP many",
            "PASS@Windows|SKIP@!Windows 1 PASS 1",
        )) {
            refused("test.A#rows\t$text")
        }
    }

    @Test(description = "the Outcome refuses no status, and a platform status beside another")
    fun theOutcomeRefusesAnImpossibleSetOfStatuses() {
        for (counts in listOf(emptyMap(), mapOf("PASS@Windows|SKIP@!Windows" to 1, "PASS" to 1))) {
            assert(runCatching { Outcome(counts) }.exceptionOrNull() is IllegalArgumentException) {
                "Outcome accepted $counts"
            }
        }
    }

    @Test(description = "a duplicate key is refused, and the message names both lines")
    fun aDuplicateKeyIsRefused() {
        // toMap() kept the last value. A second, lower count for the same test then became the
        // baseline, and a later loss down to that count went unreported.
        val message = refused("test.A#one\tPASS 3", "test.B#two\tPASS 1", "test.A#one\tPASS 1")
        assert(message.contains(":1") && message.contains(":3")) { "expected both lines, got: $message" }
        assert(message.contains("test.A#one")) { "expected the key, got: $message" }
    }

    // --- rewriting the inventory -------------------------------------------------------------------
    //
    // The write used to happen before the rules ran. A run that should fail on the suite, the
    // silent list or the factory list still replaced the baseline, and the next run compared
    // against a file written by a broken build.

    @Test(description = "a failing update leaves the baseline untouched")
    fun aFailingUpdateDoesNotWrite() {
        var written = false
        val problems = updateOrFail(
            Evidence(executed = setOf("org.testng.factory.samples.Leaked"), updatingInventory = true)
        ) { written = true }
        assert(problems.isNotEmpty()) { "expected the leak to be reported" }
        assert(!written) { "the baseline was written by a run that failed" }
    }

    @Test(description = "a clean update writes the baseline")
    fun aCleanUpdateWrites() {
        var written = false
        val problems = updateOrFail(Evidence(updatingInventory = true)) { written = true }
        assert(problems.isEmpty()) { "expected no problem, got: $problems" }
        assert(written) { "a clean update did not write the baseline" }
    }

    @Test(description = "a refresh does not write a partial skip that no line explains")
    fun aRefreshDoesNotWriteANewMixedOutcome() {
        var written = false
        val ranNow = mapOf("test.A#rows" to outcome("PASS" to 2, "SKIP" to 1))
        val problems = updateOrFail(Evidence(ranNow = ranNow, updatingInventory = true)) {
            written = true
        }
        val reported = "test.A#rows: ran PASS 2 SKIP 1, kept by hand: nothing"
        assert(problems.any { it.contains(reported) }) {
            "the partial skip was not reported: $problems"
        }
        assert(!written) { "the refresh wrote a partial skip that nobody explained" }
    }

    @Test(description = "a refresh keeps a mixed line that the run matches")
    fun aRefreshKeepsAMatchingMixedLine() {
        val name = "test.A#rows"
        val mixed = outcome("PASS" to 2, "SKIP" to 1)
        val kept = handKept("test.B#ordinary\tPASS 1", "$name\t$mixed")
        assert(kept == mapOf(name to mixed)) { "read the wrong kept entries: $kept" }
        val ranNow = mapOf(name to mixed, "test.B#ordinary" to Outcome("PASS", 1))
        var written = false
        val evidence = Evidence(ranNow = ranNow, expected = kept, updatingInventory = true)
        val problems = updateOrFail(evidence) { written = true }
        assert(problems.isEmpty()) { "expected no problem, got: $problems" }
        assert(written) { "the refresh did not write a run that matches its mixed line" }
        val toWrite = preservePlatformDependentExpectations(ranNow, kept, "Linux")
        assert(toWrite == ranNow) { "the mixed line changed: $toWrite" }
    }

    @Test(description = "a refresh does not change or drop a mixed line on its own")
    fun aRefreshDoesNotChangeAMixedLine() {
        val name = "test.A#rows"
        val kept = mapOf(name to outcome("PASS" to 2, "SKIP" to 1))
        for (ranNow in listOf(
            mapOf(name to Outcome("PASS", 3)),
            mapOf(name to outcome("PASS" to 3, "SKIP" to 1)),
            mapOf(name to outcome("PASS" to 1, "SKIP" to 2)),
        )) {
            var written = false
            val evidence = Evidence(ranNow = ranNow, expected = kept, updatingInventory = true)
            val problems = updateOrFail(evidence) { written = true }
            val reported = "$name: ran ${ranNow[name]}, kept by hand: PASS 2 SKIP 1"
            assert(problems.any { it.contains(reported) }) {
                "the changed mixed line was not reported for $ranNow: $problems"
            }
            assert(!written) { "the refresh replaced the mixed line with $ranNow" }
        }
    }

    @Test(description = "a refresh asks to restore a gone mixed test or remove its line")
    fun aRefreshDoesNotDropTheLineOfAGoneMixedTest() {
        val name = "test.A#rows"
        var written = false
        val problems = updateOrFail(
            Evidence(
                expected = mapOf(name to outcome("PASS" to 2, "SKIP" to 1)),
                updatingInventory = true,
            )
        ) { written = true }
        // One problem, and not the one that asks for an outcome to write by hand.
        val found = problems.singleOrNull().orEmpty()
        for (part in listOf("no test result", name, "Restore the tests")) {
            assert(found.contains(part)) {
                "expected the missing result alone, got:\n${problems.joinToString("\n")}"
            }
        }
        assert(!written) { "the refresh dropped the line of a gone mixed test" }
    }

    @Test(description = "a refresh refuses a partial skip of a platform-dependent test")
    fun aRefreshRefusesAMixedPlatformResult() {
        val name = "test.A#junction"
        for (osName in listOf("Windows 11", "Linux")) {
            var written = false
            val problems = updateOrFail(
                Evidence(
                    ranNow = mapOf(name to outcome("PASS" to 1, "SKIP" to 1)),
                    expected = mapOf(name to Outcome("PASS@Windows|SKIP@!Windows", 2)),
                    updatingInventory = true,
                    osName = osName,
                )
            ) { written = true }
            assert(problems.any { it.contains("$name: ran PASS 1 SKIP 1") }) {
                "not reported on $osName: $problems"
            }
            assert(!written) { "the refresh on $osName wrote a partial skip of a platform test" }
        }
    }

    @Test(description = "a refresh refuses a damaged or conflicting mixed line rather than drop it")
    fun aDamagedMixedLineCannotEraseTheExpectation() {
        val name = "test.A#rows"
        for (lines in listOf(
            listOf("$name\tPASS 2 SKIP"),
            listOf("$name\tSKIP 1 PASS 2"),
            listOf("$name\tPASS 2 SKIP 0"),
            listOf("$name PASS 2 SKIP 1"),
            listOf("$name PASS 2 SKIP"),
            listOf("${name}PASS 2 SKIP 1"),
            listOf("${name}PASSSKIP 1"),
            listOf("$name PASSSKIP 1"),
            listOf("$name\tPASSSKIP 1"),
            listOf("$name\tPASS 2,SKIP 1"),
            listOf("$name\tPASS 2;SKIP 1"),
            listOf("$name\tPASS2 SKIP1"),
            listOf("$name\tPASS 2 SKIP 1", "$name\tPASS 3"),
            listOf("$name\tPASS 2 SKIP 1", "$name\tPASS 1 SKIP 2"),
        )) {
            assert(runCatching { handKept(*lines.toTypedArray()) }.isFailure) {
                "a damaged mixed line was accepted: $lines"
            }
        }
    }

    @Test(description = "a refresh refuses a damaged line with one status too")
    fun aDamagedLineWithOneStatusStopsARefresh() {
        for (line in listOf(
            "test.A#rows\tPASS many",
            "test.A#rows\tPASS 2,3",
            "test.A#rows\tPASSED 2",
            "test.A#rows\tSKIP",
            "test.B#check_FAIL_path PASS 1",
            "test.B#check_FAIL_pathPASS 1",
        )) {
            val message = refusedByARefresh("test.C#sound\tPASS 1", line)
            for (part in listOf(":2", line, "by hand")) {
                assert(message.contains(part)) { "expected <$part> in the refusal, got: $message" }
            }
        }
        // A status word in the name of a sound line is not an outcome.
        val kept = handKept("test.B#check_FAIL_path\tPASS 1")
        assert(kept.isEmpty()) { "read a kept entry from a name: $kept" }
    }

    // --- what counts as a count ---------------------------------------------------------------------
    //
    // A generated count is always one or more, because each status is counted from its first
    // invocation. So zero or less can only arrive by damage, and it is damage that switches a rule
    // off: a baseline of 0 makes "fewer than recorded" false for every real count.

    @Test(description = "a count of zero is refused, because it hides every later count")
    fun aZeroCountIsRefused() {
        assert(Outcome.parse("PASS 0") == null) { "PASS 0 was accepted" }
    }

    @Test(description = "a negative count is refused")
    fun aNegativeCountIsRefused() {
        assert(Outcome.parse("PASS -1") == null) { "PASS -1 was accepted" }
    }

    @Test(description = "one is a real count, so it is read")
    fun aCountOfOneIsRead() {
        assert(Outcome.parse("PASS 1") == Outcome("PASS", 1)) { "PASS 1 was not read" }
    }

    @Test(description = "an inventory line with a zero count fails the build")
    fun aZeroCountInTheFileIsRefused() {
        val message = refused("test.A#one\tPASS 0")
        assert(message.contains(":1")) { "expected the line number, got: $message" }
    }

    @Test(description = "the Outcome itself refuses a count below one, whoever builds it")
    fun theOutcomeRefusesACountBelowOne() {
        for (bad in listOf(0, -1)) {
            try {
                Outcome("PASS", bad)
                throw AssertionError("Outcome accepted a count of $bad")
            } catch (expected: IllegalArgumentException) {
                // the point of the test
            }
        }
    }

    // --- the whole set together ---------------------------------------------------------------------

    @Test(description = "the shape this repository is in today passes")
    fun aHealthyRepositoryPasses() {
        assertNoProblem(
            Evidence(
                declared = setOf("org.testng.factory.FactoryTest", "org.testng.factory.ObjectIdTest"),
                mentioned = setOf(
                    "org.testng.factory.FactoryTest",
                    "org.testng.factory.ObjectIdTest",
                    "test.jar.JarTest",
                ),
                executed = setOf("org.testng.factory.ObjectIdTest", "org.testng.factory.samples.FactoryTest2"),
                ranNow = mapOf("org.testng.factory.ObjectIdTest#testId" to Outcome("PASS", 1)),
                expected = mapOf("org.testng.factory.ObjectIdTest#testId" to Outcome("PASS", 1)),
                silent = setOf("org.testng.factory.FactoryTest", "test.jar.JarTest"),
                byFactory = setOf("org.testng.factory.samples.FactoryTest2"),
            )
        )
    }

    @Test(description = "a skipped data-provider row is caught from the fork records to the rules")
    fun aSkippedRowIsCaughtFromTheForkRecords() {
        // The same record in two forks.
        val record = listOf(
            "test.A#once\tPASS",
            "test.A#rows\tPASS",
            "test.A#rows\tSKIP",
            "test.A#rows\tPASS",
        )
        val execution = executionOf(
            mapOf(
                "1" to readForkRecord("fork-1.txt", record),
                "2" to readForkRecord("fork-2.txt", record.reversed()),
            )
        )
        fun evidence(vararg inventory: String) = Evidence(
            executed = execution.classes,
            ranNow = execution.outcomes,
            forksDisagree = execution.forksDisagree,
            expected = readInventory("execution-inventory.txt", inventory.toList()),
        )
        assertProblem(
            evidence("test.A#once\tPASS 1", "test.A#rows\tPASS 3"),
            "test.A#rows: was PASS 3, now PASS 2 SKIP 1",
        )
        assertNoProblem(evidence("test.A#once\tPASS 1", "test.A#rows\tPASS 2 SKIP 1"))
    }

    @Test(description = "every problem is reported, not just the first")
    fun everyProblemIsReported() {
        val found = problems(
            Evidence(
                declared = setOf("test.Parked"),
                mentioned = setOf("test.Parked"),
                executed = setOf("org.testng.factory.samples.Leaked"),
                silent = setOf("test.Renamed"),
                byFactory = setOf("org.testng.factory.Outside"),
            )
        )
        assert(found.size == 5) { "expected five problems, got ${found.size}:\n${found.joinToString("\n")}" }
    }
}
