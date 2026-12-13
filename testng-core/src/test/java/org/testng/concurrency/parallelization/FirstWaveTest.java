package org.testng.concurrency.parallelization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.EventInfo.CLASS_NAME;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.EventInfo.METHOD_NAME;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.EventInfo.SUITE_NAME;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.EventInfo.TEST_NAME;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.TestNgRunEvent.LISTENER_TEST_METHOD_PASS;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.TestNgRunEvent.LISTENER_TEST_METHOD_START;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.TestNgRunEvent.TEST_METHOD_EXECUTION;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.getAllSuiteLevelEventLogs;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.getTestMethodLevelEventLogsForTest;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.reset;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.testng.ITestNGListener;
import org.testng.TestNG;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.testng.concurrency.samples.parallelization.BaseParallelizationTest;
import org.testng.concurrency.samples.parallelization.FactoryForTestClassAFiveMethodsWithNoDepsTwoInstancesSample;
import org.testng.concurrency.samples.parallelization.FirstWave;
import org.testng.concurrency.samples.parallelization.LateWorkerTestNgRunStateListener;
import org.testng.concurrency.samples.parallelization.TestClassAFiveMethodsWithDataProviderOnAllMethodsAndNoDepsSample;
import org.testng.concurrency.samples.parallelization.TestClassAFiveMethodsWithNoDepsSample;
import org.testng.concurrency.samples.parallelization.TestClassEFiveMethodsWithNoDepsSample;
import org.testng.concurrency.samples.parallelization.TestNgRunStateListener;
import org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.EventLog;
import org.testng.xml.XmlSuite;

/**
 * GITHUB-3306: the verifications of {@link BaseParallelizationTest} must not depend on the thread
 * scheduler, and must still fail when TestNG runs fewer test methods or suites at the same time
 * than the scenario declares.
 */
public class FirstWaveTest extends BaseParallelizationTest {

  private static final String SUITE = "FirstWaveSuite";
  private static final String TEST = "FirstWaveTest";
  private static final String OTHER_SUITE = "FirstWaveOtherSuite";
  private static final String OTHER_TEST = "FirstWaveOtherTest";

  // Longer than the 100 ms body of a sample method and the 500 ms delay that the listener applied
  // after each start before GITHUB-3306.
  private static final long LATE_WORKER_DELAY_MILLIS = 1_000;

  private static final long SEQUENTIAL_TIMEOUT_SECONDS = 5;

  // Event logs only read the ID of a thread, so these threads never start.
  private static final Thread THREAD_ONE = new Thread(() -> {});
  private static final Thread THREAD_TWO = new Thread(() -> {});

  @BeforeMethod
  public void resetTracker() {
    reset();
  }

  @Test(description = "GITHUB-3306")
  public void aLateWorkerDoesNotBreakTheFirstWaveOfTestMethods() {
    TestNG tng = runFiveMethods(XmlSuite.ParallelMode.METHODS, 5, 5, lateWorker());

    assertThat(tng.getStatus()).isZero();
    verifySimultaneousTestMethods(getTestMethodLevelEventLogsForTest(SUITE, TEST), TEST, 5);
  }

  @Test(description = "GITHUB-3306")
  public void aLateWorkerDoesNotBreakTheFirstWaveOfANonParallelDataProvider() {
    XmlSuite suite = createXmlSuite(SUITE);
    suite.setParallel(XmlSuite.ParallelMode.METHODS);
    suite.setThreadCount(5);
    createXmlTest(
        suite, TEST, TestClassAFiveMethodsWithDataProviderOnAllMethodsAndNoDepsSample.class);
    addParams(suite, SUITE, TEST, "100", "paramOne,paramTwo,paramThree");
    TestNG tng = create(suite);
    tng.addListener((ITestNGListener) lateWorker());
    FirstWave.expectTestMethods(SUITE, TEST, 5);

    tng.run();

    assertThat(tng.getStatus()).isZero();
    verifyParallelTestMethodsWithNonParallelDataProvider(
        getTestMethodLevelEventLogsForTest(SUITE, TEST),
        TEST,
        threeInvocationsOfEachMethod(),
        5,
        5);
  }

  @Test(description = "GITHUB-3306")
  public void theWaveFailsWhenTestNGRunsFewerTestMethodsAtTheSameTime() {
    FirstWave.useTimeoutSeconds(2);
    // The test declares five threads, but TestNG gets four.
    runFiveMethods(XmlSuite.ParallelMode.METHODS, 4, 5, new TestNgRunStateListener());

    assertThatThrownBy(
            () ->
                verifySimultaneousTestMethods(
                    getTestMethodLevelEventLogsForTest(SUITE, TEST), TEST, 5))
        .hasMessageContaining("TestNG did not start 5 test methods of " + SUITE + "/" + TEST);
  }

  @Test(description = "GITHUB-3306")
  public void theWaveFailsWhenTheTestMethodsRunSequentially() {
    FirstWave.useTimeoutSeconds(SEQUENTIAL_TIMEOUT_SECONDS);
    long start = System.nanoTime();
    runFiveMethods(XmlSuite.ParallelMode.NONE, 5, 5, new TestNgRunStateListener());
    long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);

    assertThatThrownBy(
            () ->
                verifySimultaneousTestMethods(
                    getTestMethodLevelEventLogsForTest(SUITE, TEST), TEST, 5))
        .hasMessageContaining("TestNG did not start 5 test methods of " + SUITE + "/" + TEST);
    // The first timeout opens the wave, so only the first method waits: the run takes about one
    // timeout plus 5 s of listener delays. If each of the four waiting methods waited for the
    // timeout, the run would take at least four timeouts.
    assertThat(elapsedMillis)
        .as("a timed-out wave lets the later members start at once")
        .isLessThan(TimeUnit.SECONDS.toMillis(SEQUENTIAL_TIMEOUT_SECONDS) * 4);
  }

  @Test(description = "GITHUB-3306")
  public void theVerificationFailsWhenTheScenarioDeclaresNoWave() {
    runFiveMethods(XmlSuite.ParallelMode.METHODS, 5, 0, new TestNgRunStateListener());

    assertThatThrownBy(
            () ->
                verifySimultaneousTestMethods(
                    getTestMethodLevelEventLogsForTest(SUITE, TEST), TEST, 5))
        .hasMessageContaining(
            "FirstWave.expectTestMethods(\"" + SUITE + "\", \"" + TEST + "\", 5)");
  }

  @Test(description = "GITHUB-3306")
  public void theSuiteWaveFailsWhenTestNGRunsTheSuitesSequentially() {
    FirstWave.useTimeoutSeconds(2);
    XmlSuite suiteOne = createXmlSuite(SUITE);
    suiteOne.setParallel(XmlSuite.ParallelMode.METHODS);
    suiteOne.setThreadCount(5);
    createXmlTest(suiteOne, TEST, TestClassAFiveMethodsWithNoDepsSample.class);
    addParams(suiteOne, SUITE, TEST, "100");
    XmlSuite suiteTwo = createXmlSuite(OTHER_SUITE);
    suiteTwo.setParallel(XmlSuite.ParallelMode.METHODS);
    suiteTwo.setThreadCount(5);
    createXmlTest(suiteTwo, OTHER_TEST, TestClassEFiveMethodsWithNoDepsSample.class);
    addParams(suiteTwo, OTHER_SUITE, OTHER_TEST, "100");
    TestNG tng = create(suiteOne, suiteTwo);
    // The scenario declares two threads for the suites, but TestNG gets one.
    tng.setSuiteThreadPoolSize(1);
    tng.addListener((ITestNGListener) new TestNgRunStateListener());
    // The method waves only keep the run short: they remove the delay after each method start.
    FirstWave.expectTestMethods(SUITE, TEST, 5);
    FirstWave.expectTestMethods(OTHER_SUITE, OTHER_TEST, 5);
    FirstWave.expectSuites(2, 2);

    tng.run();

    assertThatThrownBy(
            () -> verifyParallelSuitesWithUnequalExecutionTimes(getAllSuiteLevelEventLogs(), 2))
        .hasMessageContaining("TestNG did not start 2 suites at the same time");
  }

  @Test(description = "GITHUB-3306")
  public void aFactoryMethodMustBeDeclaredBeforeTheWavesAreDerived() {
    XmlSuite suite = createXmlSuite(SUITE);
    suite.setParallel(XmlSuite.ParallelMode.METHODS);
    suite.setThreadCount(10);
    createXmlTest(suite, TEST, FactoryForTestClassAFiveMethodsWithNoDepsTwoInstancesSample.class);

    assertThatThrownBy(() -> FirstWave.expectFirstWaves(suite))
        .hasMessageContaining(
            "Call FirstWave.expectFactoryInstances("
                + "FactoryForTestClassAFiveMethodsWithNoDepsTwoInstancesSample.class");

    FirstWave.expectFactoryInstances(
        FactoryForTestClassAFiveMethodsWithNoDepsTwoInstancesSample.class,
        TestClassAFiveMethodsWithNoDepsSample.class,
        2);
    FirstWave.expectFirstWaves(suite);
    assertThat(FirstWave.testMethodsSize(SUITE, TEST)).isEqualTo(10);
  }

  @Test(description = "GITHUB-3306")
  public void aMissingPassEventFailsTheNonParallelDataProviderVerification() {
    FirstWave.expectTestMethods(SUITE, TEST, 2);
    List<EventLog> logs = twoMethodsTwoRows();

    // The complete log passes.
    verifyParallelTestMethodsWithNonParallelDataProvider(logs, TEST, twoRowsOfAAndB(), 2, 2);

    // The same log without the last pass event fails.
    logs.remove(logs.size() - 1);
    assertThatThrownBy(
            () ->
                verifyParallelTestMethodsWithNonParallelDataProvider(
                    logs, TEST, twoRowsOfAAndB(), 2, 2))
        .hasMessageContaining(
            "Method '"
                + className()
                + ".testMethodB' is expected to start and pass 2 times, but event logs show 2 start"
                + " event logs and 1 test method pass event logs");
  }

  @Test(description = "GITHUB-3306")
  public void anExpectedMethodWithoutEventsFailsTheNonParallelDataProviderVerification() {
    FirstWave.expectTestMethods(SUITE, TEST, 2);
    Map<String, Integer> expected = twoRowsOfAAndB();
    expected.put(className() + ".testMethodC", 2);

    assertThatThrownBy(
            () ->
                verifyParallelTestMethodsWithNonParallelDataProvider(
                    twoMethodsTwoRows(), TEST, expected, 2, 2))
        .hasMessageContaining(
            "Method '"
                + className()
                + ".testMethodC' is expected to start and pass 2 times, but event logs show 0 start"
                + " event logs and 0 test method pass event logs");
  }

  @Test(description = "GITHUB-3306")
  public void aDuplicatePassEventFailsTheNonParallelDataProviderVerification() {
    FirstWave.expectTestMethods(SUITE, TEST, 2);
    List<EventLog> logs = twoMethodsTwoRows();
    // The first row of testMethodA reports its pass twice.
    logs.add(5, event(LISTENER_TEST_METHOD_PASS, THREAD_ONE, "testMethodA"));

    assertThatThrownBy(
            () ->
                verifyParallelTestMethodsWithNonParallelDataProvider(
                    logs, TEST, twoRowsOfAAndB(), 2, 2))
        .hasMessageContaining(
            "Method '"
                + className()
                + ".testMethodA' has 2 test method pass event logs for 1 start event logs");
  }

  @Test(description = "GITHUB-3306")
  public void aStartAfterTheLastExpectedPassFailsTheNonParallelDataProviderVerification() {
    FirstWave.expectTestMethods(SUITE, TEST, 2);
    List<EventLog> logs = twoMethodsTwoRows();
    // testMethodA runs a third row after both expected rows passed.
    logs.add(event(LISTENER_TEST_METHOD_START, THREAD_ONE, "testMethodA"));
    logs.add(event(TEST_METHOD_EXECUTION, THREAD_ONE, "testMethodA"));
    logs.add(event(LISTENER_TEST_METHOD_PASS, THREAD_ONE, "testMethodA"));

    assertThatThrownBy(
            () ->
                verifyParallelTestMethodsWithNonParallelDataProvider(
                    logs, TEST, twoRowsOfAAndB(), 2, 2))
        .hasMessageContaining(
            "Method '"
                + className()
                + ".testMethodA' is expected to execute only 2 times, but event logs show that it"
                + " was executed at least 3 times");
  }

  @Test(description = "GITHUB-3306")
  public void anUnexpectedMethodFailsTheNonParallelDataProviderVerification() {
    FirstWave.expectTestMethods(SUITE, TEST, 2);
    Map<String, Integer> expected = new HashMap<>();
    expected.put(className() + ".testMethodA", 2);

    assertThatThrownBy(
            () ->
                verifyParallelTestMethodsWithNonParallelDataProvider(
                    twoMethodsTwoRows(), TEST, expected, 2, 2))
        .hasMessageContaining(
            "Found event logs for method '"
                + className()
                + ".testMethodB', which the scenario does not expect");
  }

  // Two methods with two rows each, on two threads, in an order that the verification accepts.
  private static List<EventLog> twoMethodsTwoRows() {
    List<EventLog> logs = new ArrayList<>();
    logs.add(event(LISTENER_TEST_METHOD_START, THREAD_ONE, "testMethodA"));
    logs.add(event(LISTENER_TEST_METHOD_START, THREAD_TWO, "testMethodB"));
    logs.add(event(TEST_METHOD_EXECUTION, THREAD_ONE, "testMethodA"));
    logs.add(event(TEST_METHOD_EXECUTION, THREAD_TWO, "testMethodB"));
    logs.add(event(LISTENER_TEST_METHOD_PASS, THREAD_ONE, "testMethodA"));
    logs.add(event(LISTENER_TEST_METHOD_PASS, THREAD_TWO, "testMethodB"));
    logs.add(event(LISTENER_TEST_METHOD_START, THREAD_ONE, "testMethodA"));
    logs.add(event(TEST_METHOD_EXECUTION, THREAD_ONE, "testMethodA"));
    logs.add(event(LISTENER_TEST_METHOD_PASS, THREAD_ONE, "testMethodA"));
    logs.add(event(LISTENER_TEST_METHOD_START, THREAD_TWO, "testMethodB"));
    logs.add(event(TEST_METHOD_EXECUTION, THREAD_TWO, "testMethodB"));
    logs.add(event(LISTENER_TEST_METHOD_PASS, THREAD_TWO, "testMethodB"));
    return logs;
  }

  private static Map<String, Integer> twoRowsOfAAndB() {
    Map<String, Integer> expected = new HashMap<>();
    expected.put(className() + ".testMethodA", 2);
    expected.put(className() + ".testMethodB", 2);
    return expected;
  }

  private static TestNG runFiveMethods(
      XmlSuite.ParallelMode mode, int threadCount, int wave, TestNgRunStateListener listener) {
    XmlSuite suite = createXmlSuite(SUITE);
    suite.setParallel(mode);
    suite.setThreadCount(threadCount);
    createXmlTest(suite, TEST, TestClassAFiveMethodsWithNoDepsSample.class);
    addParams(suite, SUITE, TEST, "100");
    TestNG tng = create(suite);
    tng.addListener((ITestNGListener) listener);
    if (wave > 0) {
      FirstWave.expectTestMethods(SUITE, TEST, wave);
    }
    tng.run();
    return tng;
  }

  private static TestNgRunStateListener lateWorker() {
    // The fourth of five starts arrives after the other four have run their bodies.
    return new LateWorkerTestNgRunStateListener(4, LATE_WORKER_DELAY_MILLIS);
  }

  private static Map<String, Integer> threeInvocationsOfEachMethod() {
    Map<String, Integer> counts = new HashMap<>();
    for (String method :
        new String[] {"testMethodA", "testMethodB", "testMethodC", "testMethodD", "testMethodE"}) {
      counts.put(
          TestClassAFiveMethodsWithDataProviderOnAllMethodsAndNoDepsSample.class.getCanonicalName()
              + "."
              + method,
          3);
    }
    return counts;
  }

  private static String className() {
    return TestClassAFiveMethodsWithNoDepsSample.class.getCanonicalName();
  }

  private static EventLog event(
      org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.TestNgRunEvent type,
      Thread thread,
      String method) {
    return EventLog.builder()
        .setEvent(type)
        .setTimeOfEvent(System.currentTimeMillis())
        .setThread(thread)
        .addData(SUITE_NAME, SUITE)
        .addData(TEST_NAME, TEST)
        .addData(CLASS_NAME, className())
        .addData(METHOD_NAME, method)
        .build();
  }
}
