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
import org.testng.ITestNGListener;
import org.testng.TestNG;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.testng.concurrency.samples.parallelization.BaseParallelizationTest;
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
    // Each of the first four starts waits for the full timeout, so keep it short.
    FirstWave.useTimeoutSeconds(1);
    runFiveMethods(XmlSuite.ParallelMode.NONE, 5, 5, new TestNgRunStateListener());

    assertThatThrownBy(
            () ->
                verifySimultaneousTestMethods(
                    getTestMethodLevelEventLogsForTest(SUITE, TEST), TEST, 5))
        .hasMessageContaining("TestNG did not start 5 test methods of " + SUITE + "/" + TEST);
  }

  @Test(description = "GITHUB-3306")
  public void theVerificationFailsWhenTheScenarioDeclaresNoWave() {
    runFiveMethods(XmlSuite.ParallelMode.METHODS, 5, 0, new TestNgRunStateListener());

    assertThatThrownBy(
            () ->
                verifySimultaneousTestMethods(
                    getTestMethodLevelEventLogsForTest(SUITE, TEST), TEST, 5))
        .hasMessageContaining(
            "Call FirstWave.expectTestMethods(\"" + SUITE + "\", \"" + TEST + "\", 5)");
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
  public void aMissingPassEventFailsTheNonParallelDataProviderVerification() {
    FirstWave.expectTestMethods(SUITE, TEST, 2);
    Thread one = new Thread(() -> {});
    Thread two = new Thread(() -> {});
    List<EventLog> logs = new ArrayList<>();
    logs.add(event(LISTENER_TEST_METHOD_START, one, "testMethodA"));
    logs.add(event(LISTENER_TEST_METHOD_START, two, "testMethodB"));
    logs.add(event(TEST_METHOD_EXECUTION, one, "testMethodA"));
    logs.add(event(TEST_METHOD_EXECUTION, two, "testMethodB"));
    logs.add(event(LISTENER_TEST_METHOD_PASS, one, "testMethodA"));
    logs.add(event(LISTENER_TEST_METHOD_PASS, two, "testMethodB"));
    logs.add(event(LISTENER_TEST_METHOD_START, one, "testMethodA"));
    logs.add(event(TEST_METHOD_EXECUTION, one, "testMethodA"));
    logs.add(event(LISTENER_TEST_METHOD_PASS, one, "testMethodA"));
    logs.add(event(LISTENER_TEST_METHOD_START, two, "testMethodB"));
    logs.add(event(TEST_METHOD_EXECUTION, two, "testMethodB"));
    Map<String, Integer> expected = new HashMap<>();
    expected.put(className() + ".testMethodA", 2);
    expected.put(className() + ".testMethodB", 2);

    // The complete log passes.
    List<EventLog> complete = new ArrayList<>(logs);
    complete.add(event(LISTENER_TEST_METHOD_PASS, two, "testMethodB"));
    verifyParallelTestMethodsWithNonParallelDataProvider(complete, TEST, expected, 2, 2);

    // The same log without the last pass event fails.
    assertThatThrownBy(
            () -> verifyParallelTestMethodsWithNonParallelDataProvider(logs, TEST, expected, 2, 2))
        .hasMessageContaining(
            "Method '"
                + className()
                + ".testMethodB' is expected to pass 2 times, but event logs show 1 test method"
                + " pass event logs");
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
