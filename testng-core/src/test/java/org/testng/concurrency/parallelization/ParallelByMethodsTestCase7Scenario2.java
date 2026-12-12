package org.testng.concurrency.parallelization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.getAllEventLogsForSuite;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.getAllSuiteLevelEventLogs;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.getAllSuiteListenerStartEventLogs;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.getAllTestLevelEventLogs;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.getAllTestMethodLevelEventLogs;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.getSuiteAndTestLevelEventLogsForSuite;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.getSuiteLevelEventLogsForSuite;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.getSuiteListenerFinishEventLog;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.getSuiteListenerStartEventLog;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.getTestLevelEventLogsForSuite;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.getTestLevelEventLogsForTest;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.getTestListenerFinishEventLog;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.getTestListenerStartEventLog;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.getTestMethodLevelEventLogsForSuite;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.getTestMethodLevelEventLogsForTest;
import static org.testng.concurrency.samples.parallelization.TestNgRunStateTracker.reset;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.testng.ITestNGListener;
import org.testng.TestNG;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;
import org.testng.concurrency.samples.parallelization.BaseParallelizationTest;
import org.testng.concurrency.samples.parallelization.FirstWave;
import org.testng.concurrency.samples.parallelization.TestClassAFiveMethodsWithFactoryUsingDataProviderAndNoDepsSample;
import org.testng.concurrency.samples.parallelization.TestClassBFourMethodsWithFactoryUsingDataProviderAndNoDepsSample;
import org.testng.concurrency.samples.parallelization.TestClassCSixMethodsWithFactoryUsingDataProviderAndNoDepsSample;
import org.testng.concurrency.samples.parallelization.TestClassDThreeMethodsWithFactoryUsingDataProviderAndNoDepsSample;
import org.testng.concurrency.samples.parallelization.TestClassEFiveMethodsWithNoDepsSample;
import org.testng.concurrency.samples.parallelization.TestClassFSixMethodsWithFactoryUsingDataProviderAndNoDepsSample;
import org.testng.concurrency.samples.parallelization.TestNgRunStateListener;
import org.testng.concurrency.samples.parallelization.TestNgRunStateTracker;
import org.testng.log4testng.Logger;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

/**
 * This class covers PTP_TC_7, Scenario 2 in the Parallelization Test Plan.
 *
 * <p>Test Case Summary: Parallel by methods mode with sequential test suites using a factory with a
 * non-parallel data provider and there are no dependencies.
 *
 * <p>Scenario Description: Two suites with 1 and 2 tests respectively. One suite with two tests has
 * a test consisting of a single test class without a factory while the other consists of factories
 * using data providers with varying numbers of data sets which provide multiple instances of
 * multiple test classes. One suite shall consist of a single test with multiple test classes which
 * use factories with data providers with varying numbers of data sets.
 *
 * <p>1) For both suites, the thread count and parallel mode are specified at the suite level 2) The
 * thread count is less than the number of test methods for all tests in both suites, so methods
 * will have to wait for the active thread count to drop below the maximum thread count before they
 * can begin execution. The expectation is that threads will be spawned for each test method that
 * executes just as they would if there were no factories and data providers and test suites simply
 * use the default mechanism for instantiating single instances of the test classes. 3) There are NO
 * configuration methods 4) All test methods pass 5) NO ordering is specified 6) group-by-instances
 * is NOT set 7) There are no method exclusions
 */
public class ParallelByMethodsTestCase7Scenario2 extends BaseParallelizationTest {
  private static final Logger log = Logger.getLogger(ParallelByMethodsTestCase7Scenario2.class);

  private static final String SUITE_A = "TestSuiteA";
  private static final String SUITE_B = "TestSuiteB";

  private static final String SUITE_A_TEST_A = "TestSuiteA-TwoTestClassTest";

  private static final String SUITE_B_TEST_A = "TestSuiteB-SingleTestClassTest";
  private static final String SUITE_B_TEST_B = "TestSuiteB-ThreeTestClassTest";

  private Map<String, List<TestNgRunStateTracker.EventLog>> suiteEventLogsMap = new HashMap<>();
  private Map<String, List<TestNgRunStateTracker.EventLog>> testEventLogsMap = new HashMap<>();

  private List<TestNgRunStateTracker.EventLog> suiteLevelEventLogs;
  private List<TestNgRunStateTracker.EventLog> testLevelEventLogs;
  private List<TestNgRunStateTracker.EventLog> testMethodLevelEventLogs;

  private List<TestNgRunStateTracker.EventLog> suiteOneSuiteAndTestLevelEventLogs;
  private List<TestNgRunStateTracker.EventLog> suiteOneSuiteLevelEventLogs;
  private List<TestNgRunStateTracker.EventLog> suiteOneTestLevelEventLogs;
  private List<TestNgRunStateTracker.EventLog> suiteOneTestMethodLevelEventLogs;

  private List<TestNgRunStateTracker.EventLog> suiteTwoSuiteAndTestLevelEventLogs;
  private List<TestNgRunStateTracker.EventLog> suiteTwoSuiteLevelEventLogs;
  private List<TestNgRunStateTracker.EventLog> suiteTwoTestLevelEventLogs;
  private List<TestNgRunStateTracker.EventLog> suiteTwoTestMethodLevelEventLogs;

  private List<TestNgRunStateTracker.EventLog> suiteOneTestOneTestMethodLevelEventLogs;

  private List<TestNgRunStateTracker.EventLog> suiteTwoTestOneTestMethodLevelEventLogs;
  private List<TestNgRunStateTracker.EventLog> suiteTwoTestTwoTestMethodLevelEventLogs;

  private TestNgRunStateTracker.EventLog suiteOneSuiteListenerOnStartEventLog;
  private TestNgRunStateTracker.EventLog suiteOneSuiteListenerOnFinishEventLog;

  private TestNgRunStateTracker.EventLog suiteTwoSuiteListenerOnStartEventLog;
  private TestNgRunStateTracker.EventLog suiteTwoSuiteListenerOnFinishEventLog;

  private TestNgRunStateTracker.EventLog suiteOneTestOneListenerOnStartEventLog;
  private TestNgRunStateTracker.EventLog suiteOneTestOneListenerOnFinishEventLog;

  private TestNgRunStateTracker.EventLog suiteTwoTestOneListenerOnStartEventLog;
  private TestNgRunStateTracker.EventLog suiteTwoTestOneListenerOnFinishEventLog;
  private TestNgRunStateTracker.EventLog suiteTwoTestTwoListenerOnStartEventLog;
  private TestNgRunStateTracker.EventLog suiteTwoTestTwoListenerOnFinishEventLog;

  @BeforeClass
  public void setUp() {
    reset();

    XmlSuite suiteOne = createXmlSuite(SUITE_A);
    XmlSuite suiteTwo = createXmlSuite(SUITE_B);

    suiteOne.setParallel(XmlSuite.ParallelMode.METHODS);
    suiteOne.setThreadCount(25);

    createXmlTest(
        suiteOne,
        SUITE_A_TEST_A,
        TestClassAFiveMethodsWithFactoryUsingDataProviderAndNoDepsSample.class,
        TestClassCSixMethodsWithFactoryUsingDataProviderAndNoDepsSample.class);
    createXmlTest(suiteTwo, SUITE_B_TEST_A, TestClassEFiveMethodsWithNoDepsSample.class);
    createXmlTest(
        suiteTwo,
        SUITE_B_TEST_B,
        TestClassDThreeMethodsWithFactoryUsingDataProviderAndNoDepsSample.class,
        TestClassBFourMethodsWithFactoryUsingDataProviderAndNoDepsSample.class,
        TestClassFSixMethodsWithFactoryUsingDataProviderAndNoDepsSample.class);

    suiteTwo.setParallel(XmlSuite.ParallelMode.METHODS);

    for (XmlTest test : suiteTwo.getTests()) {
      if (test.getName().equals(SUITE_B_TEST_A)) {
        test.setThreadCount(3);
      } else {
        test.setThreadCount(40);
      }
    }

    addParams(
        suiteOne,
        SUITE_A,
        SUITE_A_TEST_A,
        "100",
        TestClassAFiveMethodsWithFactoryUsingDataProviderAndNoDepsSample.class.getCanonicalName()
            + "(paramOne,paramTwo,paramThree)"
            + TestClassCSixMethodsWithFactoryUsingDataProviderAndNoDepsSample.class
                .getCanonicalName()
            + "(paramOne,paramTwo,paramThree,paramFour)");

    addParams(suiteTwo, SUITE_B, SUITE_B_TEST_A, "100");

    addParams(
        suiteTwo,
        SUITE_B,
        SUITE_B_TEST_B,
        "100",
        TestClassDThreeMethodsWithFactoryUsingDataProviderAndNoDepsSample.class.getCanonicalName()
            + "(paramOne,paramTwo,paramThree)"
            + TestClassBFourMethodsWithFactoryUsingDataProviderAndNoDepsSample.class
                .getCanonicalName()
            + "(paramOne,paramTwo,paramThree,paramFour)"
            + TestClassFSixMethodsWithFactoryUsingDataProviderAndNoDepsSample.class
                .getCanonicalName()
            + "(paramOne,paramTwo,paramThree,paramFour,paramFive)");

    TestNG tng = create(suiteOne, suiteTwo);
    tng.addListener((ITestNGListener) new TestNgRunStateListener());

    log.debug(
        "Beginning ParallelByMethodsTestCase7Scenario2. This test scenario consists of two "
            + "suites with 1 and 2 tests respectively. One suite with two tests has a test consisting of a single "
            + "test class without a factory while the other consists of factories using data providers with "
            + "varying numbers of data sets which provide multiple instances of multiple test classes. One suite "
            + "shall consist of a single test with multiple test classes which use factories with data providers "
            + "with varying numbers of data sets. There are no dependencies.");

    log.debug(
        "Suite: "
            + SUITE_A
            + ", Test: "
            + SUITE_A_TEST_A
            + ", Test classes: "
            + TestClassAFiveMethodsWithFactoryUsingDataProviderAndNoDepsSample.class
                .getCanonicalName()
            + ", "
            + TestClassCSixMethodsWithFactoryUsingDataProviderAndNoDepsSample.class
                .getCanonicalName()
            + ". Thread count: 25");

    log.debug(
        "Suite: "
            + SUITE_B
            + ", Test: "
            + SUITE_B_TEST_A
            + ", Test class: "
            + TestClassEFiveMethodsWithNoDepsSample.class.getCanonicalName()
            + ". Thread count: 3");

    log.debug(
        "Suite "
            + SUITE_B
            + ", Test: "
            + SUITE_B_TEST_B
            + ", Test classes: "
            + TestClassDThreeMethodsWithFactoryUsingDataProviderAndNoDepsSample.class
            + ", "
            + TestClassBFourMethodsWithFactoryUsingDataProviderAndNoDepsSample.class
            + ", "
            + TestClassFSixMethodsWithFactoryUsingDataProviderAndNoDepsSample.class
            + ". Thread count: 40");

    // The positional verifications need the first wave of each run to start together.
    FirstWave.expectTestMethods(SUITE_A, SUITE_A_TEST_A, 25);
    FirstWave.expectTestMethods(SUITE_B, SUITE_B_TEST_A, 3);
    FirstWave.expectTestMethods(SUITE_B, SUITE_B_TEST_B, 40);

    tng.run();

    suiteLevelEventLogs = getAllSuiteLevelEventLogs();
    testLevelEventLogs = getAllTestLevelEventLogs();
    testMethodLevelEventLogs = getAllTestMethodLevelEventLogs();

    suiteOneSuiteAndTestLevelEventLogs = getSuiteAndTestLevelEventLogsForSuite(SUITE_A);
    suiteOneSuiteLevelEventLogs = getSuiteLevelEventLogsForSuite(SUITE_A);
    suiteOneTestLevelEventLogs = getTestLevelEventLogsForSuite(SUITE_A);

    suiteTwoSuiteAndTestLevelEventLogs = getSuiteAndTestLevelEventLogsForSuite(SUITE_B);
    suiteTwoSuiteLevelEventLogs = getSuiteLevelEventLogsForSuite(SUITE_B);
    suiteTwoTestLevelEventLogs = getTestLevelEventLogsForSuite(SUITE_B);

    suiteEventLogsMap.put(SUITE_A, getAllEventLogsForSuite(SUITE_A));
    suiteEventLogsMap.put(SUITE_B, getAllEventLogsForSuite(SUITE_B));

    suiteOneTestMethodLevelEventLogs = getTestMethodLevelEventLogsForSuite(SUITE_A);
    suiteTwoTestMethodLevelEventLogs = getTestMethodLevelEventLogsForSuite(SUITE_B);

    suiteOneTestOneTestMethodLevelEventLogs =
        getTestMethodLevelEventLogsForTest(SUITE_A, SUITE_A_TEST_A);

    suiteTwoTestOneTestMethodLevelEventLogs =
        getTestMethodLevelEventLogsForTest(SUITE_B, SUITE_B_TEST_A);
    suiteTwoTestTwoTestMethodLevelEventLogs =
        getTestMethodLevelEventLogsForTest(SUITE_B, SUITE_B_TEST_B);

    testEventLogsMap.put(SUITE_B_TEST_A, getTestLevelEventLogsForTest(SUITE_B, SUITE_B_TEST_A));
    testEventLogsMap.put(SUITE_B_TEST_B, getTestLevelEventLogsForTest(SUITE_B, SUITE_B_TEST_B));

    suiteOneSuiteListenerOnStartEventLog = getSuiteListenerStartEventLog(SUITE_A);
    suiteOneSuiteListenerOnFinishEventLog = getSuiteListenerFinishEventLog(SUITE_A);

    suiteTwoSuiteListenerOnStartEventLog = getSuiteListenerStartEventLog(SUITE_B);
    suiteTwoSuiteListenerOnFinishEventLog = getSuiteListenerFinishEventLog(SUITE_B);

    suiteOneTestOneListenerOnStartEventLog = getTestListenerStartEventLog(SUITE_A, SUITE_A_TEST_A);
    suiteOneTestOneListenerOnFinishEventLog =
        getTestListenerFinishEventLog(SUITE_A, SUITE_A_TEST_A);

    suiteTwoTestOneListenerOnStartEventLog = getTestListenerStartEventLog(SUITE_B, SUITE_B_TEST_A);
    suiteTwoTestOneListenerOnFinishEventLog =
        getTestListenerFinishEventLog(SUITE_B, SUITE_B_TEST_A);

    suiteTwoTestTwoListenerOnStartEventLog = getTestListenerStartEventLog(SUITE_B, SUITE_B_TEST_B);
    suiteTwoTestTwoListenerOnFinishEventLog =
        getTestListenerFinishEventLog(SUITE_B, SUITE_B_TEST_B);
  }

  // Verifies that the expected number of suite, test and test method level events were logged for
  // each of the three
  // suites.
  @Test
  public void sanityCheck() {
    assertThat(suiteLevelEventLogs.size())
        .withFailMessage(
            "There should be 4 suite level events logged for "
                + SUITE_A
                + " and "
                + SUITE_B
                + ": "
                + suiteLevelEventLogs)
        .isEqualTo(4);
    assertThat(testLevelEventLogs.size())
        .withFailMessage(
            "There should be 6 test level events logged for "
                + SUITE_A
                + " and "
                + SUITE_B
                + ": "
                + testLevelEventLogs)
        .isEqualTo(6);

    assertThat(testMethodLevelEventLogs.size())
        .withFailMessage(
            "There should 267 test method level events logged for "
                + SUITE_A
                + " and "
                + SUITE_B
                + ": "
                + testMethodLevelEventLogs)
        .isEqualTo(297);

    assertThat(suiteOneSuiteLevelEventLogs.size())
        .withFailMessage(
            "There should be 2 suite level events logged for "
                + SUITE_A
                + ": "
                + suiteOneSuiteLevelEventLogs)
        .isEqualTo(2);
    assertThat(suiteOneTestLevelEventLogs.size())
        .withFailMessage(
            "There should be 2 test level events logged for "
                + SUITE_A
                + ": "
                + suiteOneTestLevelEventLogs)
        .isEqualTo(2);
    assertThat(suiteOneTestMethodLevelEventLogs.size())
        .withFailMessage(
            "There should be 117 test method level events "
                + "logged for "
                + SUITE_A
                + ": "
                + suiteOneTestMethodLevelEventLogs)
        .isEqualTo(117);

    assertThat(suiteTwoSuiteLevelEventLogs.size())
        .withFailMessage(
            "There should be 2 suite level events logged for "
                + SUITE_B
                + ": "
                + suiteTwoSuiteLevelEventLogs)
        .isEqualTo(2);
    assertThat(suiteTwoTestLevelEventLogs.size())
        .withFailMessage(
            "There should be 4 test level events logged for "
                + SUITE_B
                + ": "
                + suiteTwoTestLevelEventLogs)
        .isEqualTo(4);
    assertThat(suiteTwoTestMethodLevelEventLogs.size())
        .withFailMessage(
            "There should be 180 test method level events "
                + "logged for "
                + SUITE_B
                + ": "
                + suiteTwoTestMethodLevelEventLogs)
        .isEqualTo(180);
  }

  // Verify that all the events in the second suite run have timestamps later than the suite
  // listener's onFinish event
  // for the first suite run.
  // Verify that all suite level events run in the same thread
  @Test
  public void verifySuitesRunSequentiallyInSameThread() {
    verifySequentialSuites(suiteLevelEventLogs, suiteEventLogsMap);
  }

  // For all suites, verify that the test level events run sequentially because the parallel mode is
  // by methods only.
  @Test
  public void verifySuiteAndTestLevelEventsRunInSequentialOrderForIndividualSuites() {

    verifySequentialTests(
        suiteOneSuiteAndTestLevelEventLogs,
        suiteOneTestLevelEventLogs,
        suiteOneSuiteListenerOnStartEventLog,
        suiteOneSuiteListenerOnFinishEventLog);

    verifySequentialTests(
        suiteTwoSuiteAndTestLevelEventLogs,
        suiteTwoTestLevelEventLogs,
        suiteTwoSuiteListenerOnStartEventLog,
        suiteTwoSuiteListenerOnFinishEventLog);
  }

  // Verify the expected number of test class instances for the test method events.
  // Verify that the same test class instances are associated with each of the test methods from the
  // sample test class
  @Test
  public void verifyNumberOfInstanceOfTestClassForAllTestMethodsForAllSuites() {

    verifyNumberOfInstancesOfTestClassesForMethods(
        SUITE_A,
        SUITE_A_TEST_A,
        Arrays.asList(
            TestClassAFiveMethodsWithFactoryUsingDataProviderAndNoDepsSample.class,
            TestClassCSixMethodsWithFactoryUsingDataProviderAndNoDepsSample.class),
        3,
        4);

    verifySameInstancesOfTestClassesAssociatedWithMethods(
        SUITE_A,
        SUITE_A_TEST_A,
        Arrays.asList(
            TestClassAFiveMethodsWithFactoryUsingDataProviderAndNoDepsSample.class,
            TestClassCSixMethodsWithFactoryUsingDataProviderAndNoDepsSample.class));

    verifyNumberOfInstancesOfTestClassForMethods(
        SUITE_B, SUITE_B_TEST_A, TestClassEFiveMethodsWithNoDepsSample.class, 1);

    verifySameInstancesOfTestClassAssociatedWithMethods(
        SUITE_B, SUITE_B_TEST_A, TestClassEFiveMethodsWithNoDepsSample.class);

    verifyNumberOfInstancesOfTestClassesForMethods(
        SUITE_B,
        SUITE_B_TEST_B,
        Arrays.asList(
            TestClassDThreeMethodsWithFactoryUsingDataProviderAndNoDepsSample.class,
            TestClassBFourMethodsWithFactoryUsingDataProviderAndNoDepsSample.class,
            TestClassFSixMethodsWithFactoryUsingDataProviderAndNoDepsSample.class),
        3,
        4,
        5);
  }

  // Verify that the test method listener's onTestStart method runs after the test listener's
  // onStart method for
  // all the test methods in all tests and suites.
  @Test
  public void
      verifyTestLevelMethodLevelEventLogsOccurBetweenAfterTestListenerStartAndFinishEventLogs() {
    verifyEventsOccurBetween(
        suiteOneTestOneListenerOnStartEventLog,
        suiteOneTestOneTestMethodLevelEventLogs,
        suiteOneTestOneListenerOnFinishEventLog,
        "All of the test method level event logs for "
            + SUITE_A_TEST_A
            + " should have timestamps between the test listener's onStart and onFinish "
            + "event logs for "
            + SUITE_A_TEST_A
            + ". Test listener onStart event log: "
            + suiteOneTestOneListenerOnStartEventLog
            + ". Test listener onFinish event log: "
            + suiteOneTestOneListenerOnFinishEventLog
            + ". Test method level event logs: "
            + suiteOneTestOneTestMethodLevelEventLogs);

    verifyEventsOccurBetween(
        suiteTwoTestOneListenerOnStartEventLog,
        suiteTwoTestOneTestMethodLevelEventLogs,
        suiteTwoTestOneListenerOnFinishEventLog,
        "All of the test method level event logs for "
            + SUITE_B_TEST_A
            + " should have timestamps between the test listener's onStart and onFinish "
            + "event logs for "
            + SUITE_B_TEST_A
            + ". Test listener onStart event log: "
            + suiteTwoTestOneListenerOnStartEventLog
            + ". Test listener onFinish event log: "
            + suiteTwoTestOneListenerOnFinishEventLog
            + ". Test method level event logs: "
            + suiteTwoTestOneTestMethodLevelEventLogs);

    verifyEventsOccurBetween(
        suiteTwoTestTwoListenerOnStartEventLog,
        suiteTwoTestTwoTestMethodLevelEventLogs,
        suiteTwoTestTwoListenerOnFinishEventLog,
        "All of the test method level event logs for "
            + SUITE_B_TEST_B
            + " should have timestamps between the test listener's onStart and onFinish "
            + "event logs for "
            + SUITE_B_TEST_B
            + ". Test listener onStart event log: "
            + suiteTwoTestTwoListenerOnStartEventLog
            + ". Test listener onFinish event log: "
            + suiteTwoTestTwoListenerOnFinishEventLog
            + ". Test method level event logs: "
            + suiteTwoTestTwoTestMethodLevelEventLogs);
  }

  // Verifies that the method level events all run in different threads from the test and suite
  // level events.
  // Verifies that the test method listener and execution events for a given test method all run in
  // the same thread.
  @Test
  public void verifyThatMethodLevelEventsRunInDifferentThreadsFromSuiteAndTestLevelEvents() {

    verifyEventThreadsSpawnedAfter(
        getAllSuiteListenerStartEventLogs().get(0).getThreadId(),
        testMethodLevelEventLogs,
        "All the thread IDs for the test method level events should be greater than the thread ID for the "
            + "suite and test level events. The expectation is that since the suite and test level events "
            + "are running sequentially, and all the test methods are running in parallel, new threads "
            + "will be spawned after the thread executing the suite and test level events when new methods "
            + "begin executing. Suite and test level events thread ID: "
            + getAllSuiteListenerStartEventLogs().get(0).getThreadId()
            + ". Test method level event logs: "
            + testMethodLevelEventLogs);

    verifyEventsForTestMethodsRunInTheSameThread(
        TestClassAFiveMethodsWithFactoryUsingDataProviderAndNoDepsSample.class,
        SUITE_A,
        SUITE_A_TEST_A);
    verifyEventsForTestMethodsRunInTheSameThread(
        TestClassCSixMethodsWithFactoryUsingDataProviderAndNoDepsSample.class,
        SUITE_A,
        SUITE_A_TEST_A);

    verifyEventsForTestMethodsRunInTheSameThread(
        TestClassEFiveMethodsWithNoDepsSample.class, SUITE_B, SUITE_B_TEST_A);

    verifyEventsForTestMethodsRunInTheSameThread(
        TestClassDThreeMethodsWithFactoryUsingDataProviderAndNoDepsSample.class,
        SUITE_B,
        SUITE_B_TEST_B);
    verifyEventsForTestMethodsRunInTheSameThread(
        TestClassBFourMethodsWithFactoryUsingDataProviderAndNoDepsSample.class,
        SUITE_B,
        SUITE_B_TEST_B);
    verifyEventsForTestMethodsRunInTheSameThread(
        TestClassFSixMethodsWithFactoryUsingDataProviderAndNoDepsSample.class,
        SUITE_B,
        SUITE_B_TEST_B);
  }

  // Verify that the methods are run in separate threads.
  @Test
  public void verifyThatTestMethodsRunInParallelThreads() {
    verifySimultaneousTestMethods(
        getTestMethodLevelEventLogsForTest(SUITE_A, SUITE_A_TEST_A), SUITE_A_TEST_A, 25);
    verifySimultaneousTestMethods(
        getTestMethodLevelEventLogsForTest(SUITE_B, SUITE_B_TEST_A), SUITE_B_TEST_A, 3);
    verifySimultaneousTestMethods(
        getTestMethodLevelEventLogsForTest(SUITE_B, SUITE_B_TEST_B), SUITE_B_TEST_B, 40);
  }
}
