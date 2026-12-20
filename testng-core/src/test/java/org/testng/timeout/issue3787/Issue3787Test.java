package org.testng.timeout.issue3787;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.TimeUnit;
import org.testng.ITestNGListener;
import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.internal.ExitCode;
import org.testng.internal.RuntimeBehavior;
import org.testng.internal.thread.ThreadTimeoutException;
import org.testng.reporters.FailedReporter;
import org.testng.timeout.samples.issue3787.CommonPoolFactory;
import org.testng.timeout.samples.issue3787.HeldBeforeMethodSample;
import org.testng.timeout.samples.issue3787.HeldGroupSetUpSample;
import org.testng.timeout.samples.issue3787.HeldLazyFactorySample;
import org.testng.timeout.samples.issue3787.HeldThenCountedSample;
import org.testng.timeout.samples.issue3787.HeldThenOthersSample;
import org.testng.timeout.samples.issue3787.InvocationTimeOutSample;
import org.testng.timeout.samples.issue3787.LongMethodSample;
import org.testng.timeout.samples.issue3787.QuickSample;
import org.testng.timeout.samples.issue3787.RaisedTimeOutSample;
import org.testng.timeout.samples.issue3787.SharedSetUpSample;
import org.testng.timeout.samples.issue3787.ShortMethodsSample;
import org.testng.timeout.samples.issue3787.SlowBeforeClassSample;
import org.testng.timeout.samples.issue3787.SlowBeforeMethodSample;
import org.testng.timeout.samples.issue3787.SlowStepsSample;
import org.testng.timeout.samples.issue3787.SlowSuccessListener;
import org.testng.timeout.samples.issue3787.ThrowingFailureListener;
import org.testng.timeout.samples.issue3789.HeldSample;
import org.testng.xml.XmlSuite;
import test.SimpleBaseTest;

/**
 * Under {@code parallel="methods"}, {@code classes} and {@code instances}, the XML time-out limits
 * each method, not the whole {@code <test>}. A method that ignores the interruption is still
 * reported, and the run does not wait for it.
 */
public class Issue3787Test extends SimpleBaseTest {

  @AfterMethod(alwaysRun = true)
  public void releaseHold() throws InterruptedException {
    HeldSample.release.countDown();
    if (HeldSample.entered.getCount() == 0) {
      assertThat(HeldSample.awaitWorkerEnd(10_000)).as("the held method returned").isTrue();
    }
  }

  @DataProvider
  public static Object[][] modes() {
    return new Object[][] {
      {XmlSuite.ParallelMode.METHODS},
      {XmlSuite.ParallelMode.CLASSES},
      {XmlSuite.ParallelMode.INSTANCES}
    };
  }

  @Test(description = "GITHUB-3787", dataProvider = "modes")
  public void aMethodThatIgnoresTheInterruptionFailsAndTheRunDoesNotWaitForIt(
      XmlSuite.ParallelMode mode) {
    HeldSample.arm();
    TestListenerAdapter tla = new TestListenerAdapter();
    TestNG testng = create(suite(mode, 2, HeldSample.class));
    testng.addListener((ITestNGListener) tla);

    long start = System.nanoTime();
    testng.run();
    long millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);

    assertThat(tla.getFailedTests())
        .singleElement()
        .satisfies(
            result -> {
              assertThat(result.getName()).isEqualTo("held");
              assertThat(result.getThrowable()).isInstanceOf(ThreadTimeoutException.class);
            });
    assertThat(testng.getStatus()).isEqualTo(ExitCode.FAILED);
    assertThat(HeldSample.returned.getCount()).as("the held method still runs").isEqualTo(1);
    assertThat(millis).as("the run did not wait for the held method").isLessThan(10_000);
  }

  /** Each method ends within the time-out, so each one passes, whatever the thread count. */
  @Test(description = "GITHUB-3787", dataProvider = "modes")
  public void methodsThatEachEndInTimeAllPass(XmlSuite.ParallelMode mode) {
    TestListenerAdapter tla = new TestListenerAdapter();
    TestNG testng = create(suite(mode, 1, ShortMethodsSample.class));
    testng.addListener((ITestNGListener) tla);

    testng.run();

    assertThat(tla.getPassedTests())
        .extracting(ITestResult::getName)
        .containsExactlyInAnyOrder("a", "b", "c");
    assertThat(tla.getFailedTests()).isEmpty();
    assertThat(tla.getSkippedTests()).isEmpty();
    assertThat(testng.getStatus()).isZero();
  }

  /** A time-out of 0 means no time-out, so it stops no method. */
  @Test(description = "GITHUB-3836", dataProvider = "modes")
  public void aTimeOutOfZeroStopsNoMethod(XmlSuite.ParallelMode mode) {
    TestListenerAdapter tla = new TestListenerAdapter();
    XmlSuite suite = suite(mode, 1, ShortMethodsSample.class);
    suite.setTimeOut("0");
    createXmlTest(suite, "long", LongMethodSample.class);
    TestNG testng = create(suite);
    testng.addListener((ITestNGListener) tla);

    testng.run();

    assertThat(tla.getPassedTests())
        .extracting(ITestResult::getName)
        .containsExactlyInAnyOrder("a", "b", "c", "slow");
    assertThat(testng.getStatus()).isZero();
  }

  /** With one thread, the held method blocks the others. They are skipped, not lost. */
  @Test(description = "GITHUB-3787")
  public void theMethodsBehindAHeldMethodAreSkipped() {
    HeldSample.arm();
    TestListenerAdapter tla = new TestListenerAdapter();
    TestNG testng = create(suite(XmlSuite.ParallelMode.METHODS, 1, HeldThenOthersSample.class));
    testng.addListener((ITestNGListener) tla);

    testng.run();

    assertThat(tla.getFailedTests()).extracting(ITestResult::getName).containsExactly("held");
    assertThat(tla.getSkippedTests())
        .extracting(ITestResult::getName)
        .containsExactlyInAnyOrder("quick", "later");
    assertThat(testng.getStatus()).isEqualTo(ExitCode.FAILED | ExitCode.SKIPPED);
  }

  /** With two threads, the other methods run on the free thread and pass. */
  @Test(description = "GITHUB-3787")
  public void aFreeThreadStillRunsTheOtherMethods() {
    HeldSample.arm();
    TestListenerAdapter tla = new TestListenerAdapter();
    TestNG testng = create(suite(XmlSuite.ParallelMode.METHODS, 2, HeldThenOthersSample.class));
    testng.addListener((ITestNGListener) tla);

    testng.run();

    assertThat(tla.getFailedTests()).extracting(ITestResult::getName).containsExactly("held");
    assertThat(tla.getPassedTests())
        .extracting(ITestResult::getName)
        .containsExactlyInAnyOrder("quick", "later");
    assertThat(testng.getStatus()).isEqualTo(ExitCode.FAILED);
  }

  /**
   * A configuration method has no time-out of its own, so nothing marks it as late. The run still
   * stops waiting once nothing starts or ends for longer than the time-out.
   */
  @Test(description = "GITHUB-3787")
  public void aHeldConfigurationMethodDoesNotHoldTheRun() {
    HeldSample.arm();
    TestListenerAdapter tla = new TestListenerAdapter();
    TestNG testng = create(suite(XmlSuite.ParallelMode.METHODS, 2, HeldBeforeMethodSample.class));
    testng.addListener((ITestNGListener) tla);

    long start = System.nanoTime();
    testng.run();
    long millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);

    assertThat(tla.getConfigurationFailures())
        .singleElement()
        .satisfies(
            result -> {
              assertThat(result.getName()).isEqualTo("setUp");
              assertThat(result.getThrowable()).isInstanceOf(ThreadTimeoutException.class);
            });
    assertThat(tla.getSkippedTests()).extracting(ITestResult::getName).containsExactly("test");
    assertThat(testng.getStatus()).isEqualTo(ExitCode.FAILED | ExitCode.SKIPPED);
    assertThat(HeldSample.returned.getCount()).as("the held method still runs").isEqualTo(1);
    assertThat(millis).as("the run did not wait for the held method").isLessThan(10_000);
  }

  /** A configuration method that ends within its own time-out is not stopped as stuck. */
  @Test(description = "GITHUB-3787")
  public void aConfigurationMethodWithALongerTimeOutOfItsOwnEndsNormally() {
    TestListenerAdapter tla = new TestListenerAdapter();
    XmlSuite suite = createXmlSuite("issue3787-slow-configuration");
    suite.setParallel(XmlSuite.ParallelMode.METHODS);
    suite.setThreadCount(2);
    createXmlTest(suite, "t", SlowBeforeMethodSample.class);
    TestNG testng = create(suite);
    testng.addListener((ITestNGListener) tla);

    testng.run();

    assertThat(tla.getConfigurationFailures()).isEmpty();
    assertThat(tla.getPassedTests()).extracting(ITestResult::getName).containsExactly("test");
    assertThat(testng.getStatus()).isZero();
  }

  /**
   * Without an XML time-out, a configuration method has no time-out, so the run waits for it, as on
   * master.
   */
  @Test(description = "GITHUB-3787")
  public void aSlowConfigurationMethodWithNoTimeOutEndsNormally() {
    TestListenerAdapter tla = new TestListenerAdapter();
    XmlSuite suite = createXmlSuite("issue3787-slow-before-class");
    suite.setParallel(XmlSuite.ParallelMode.METHODS);
    suite.setThreadCount(2);
    createXmlTest(suite, "t", SlowBeforeClassSample.class);
    TestNG testng = create(suite);
    testng.addListener((ITestNGListener) tla);

    testng.run();

    assertThat(tla.getConfigurationFailures()).isEmpty();
    assertThat(tla.getPassedTests())
        .extracting(ITestResult::getName)
        .containsExactlyInAnyOrder("a", "b");
    assertThat(testng.getStatus()).isZero();
  }

  /** A time-out that code raises while the graph runs also raises the limit of the wait. */
  @Test(description = "GITHUB-3787")
  public void aTimeOutRaisedAtRunTimeRaisesTheLimit() {
    TestListenerAdapter tla = new TestListenerAdapter();
    XmlSuite suite = suite(XmlSuite.ParallelMode.METHODS, 1, RaisedTimeOutSample.class);
    TestNG testng = create(suite);
    testng.addListener((ITestNGListener) tla);

    testng.run();

    assertThat(tla.getPassedTests()).extracting(ITestResult::getName).containsExactly("slow");
    assertThat(testng.getStatus()).isZero();
  }

  /**
   * A listener that throws for a time-out result is logged. The run goes on to the next {@code
   * <test>}, as when a listener throws on a worker thread.
   */
  @Test(description = "GITHUB-3787")
  public void aListenerThatThrowsForATimeOutResultDoesNotStopTheRun() {
    HeldSample.arm();
    TestListenerAdapter tla = new TestListenerAdapter();
    XmlSuite suite = suite(XmlSuite.ParallelMode.METHODS, 2, HeldSample.class);
    createXmlTest(suite, "next", QuickSample.class);
    TestNG testng = create(suite);
    testng.addListener((ITestNGListener) new ThrowingFailureListener());
    testng.addListener((ITestNGListener) tla);

    testng.run();

    assertThat(tla.getFailedTests()).extracting(ITestResult::getName).containsExactly("held");
    assertThat(tla.getPassedTests()).extracting(ITestResult::getName).containsExactly("quick");
    assertThat(testng.getStatus() & ExitCode.FAILED).isEqualTo(ExitCode.FAILED);
  }

  /**
   * The held method of the first {@code <test>} keeps the only thread of the shared pool. The
   * second {@code <test>} cannot start its methods, and the run does not wait for them.
   */
  @Test(description = "GITHUB-3787")
  public void aSharedPoolThatAHeldMethodKeepsDoesNotHoldTheNextTest() {
    HeldSample.arm();
    TestListenerAdapter tla = new TestListenerAdapter();
    XmlSuite suite = suite(XmlSuite.ParallelMode.METHODS, 1, HeldSample.class);
    suite.shouldUseGlobalThreadPool(true);
    createXmlTest(suite, "next", ShortMethodsSample.class);
    TestNG testng = create(suite);
    testng.addListener((ITestNGListener) tla);

    long start = System.nanoTime();
    testng.run();
    long millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);

    assertThat(tla.getFailedTests()).extracting(ITestResult::getName).containsExactly("held");
    assertThat(tla.getSkippedTests())
        .extracting(ITestResult::getName)
        .containsExactlyInAnyOrder("a", "b", "c");
    assertThat(HeldSample.returned.getCount()).as("the held method still runs").isEqualTo(1);
    assertThat(millis).as("the run did not wait for the held method").isLessThan(10_000);
  }

  /**
   * A data provider and a listener can take longer than the time-out of the method. The {@code
   * <test>} still has its XML time-out, as on master, so the run does not stop them.
   */
  @Test(description = "GITHUB-3787")
  public void aSlowDataProviderOrListenerWithinTheXmlTimeOutEndsNormally() {
    TestListenerAdapter tla = new TestListenerAdapter();
    XmlSuite suite = suite(XmlSuite.ParallelMode.METHODS, 1, SlowStepsSample.class);
    suite.setTimeOut("3000");
    TestNG testng = create(suite);
    testng.addListener((ITestNGListener) new SlowSuccessListener());
    testng.addListener((ITestNGListener) tla);

    testng.run();

    assertThat(tla.getPassedTests()).extracting(ITestResult::getName).containsExactly("a", "a");
    assertThat(tla.getFailedTests()).isEmpty();
    assertThat(tla.getSkippedTests()).isEmpty();
    assertThat(testng.getStatus()).isZero();
  }

  /** In memory-friendly mode, a result holds a copy of its method. It still counts for it. */
  @Test(description = "GITHUB-3787")
  public void inMemoryFriendlyModeTheMethodsThatPassedGetNoTimeOutResult() {
    HeldSample.arm();
    TestListenerAdapter tla = new TestListenerAdapter();
    TestNG testng = create(suite(XmlSuite.ParallelMode.METHODS, 2, HeldThenOthersSample.class));
    testng.addListener((ITestNGListener) tla);

    System.setProperty(RuntimeBehavior.MEMORY_FRIENDLY_MODE, "true");
    try {
      testng.run();
    } finally {
      System.clearProperty(RuntimeBehavior.MEMORY_FRIENDLY_MODE);
    }

    assertThat(tla.getFailedTests()).extracting(ITestResult::getName).containsExactly("held");
    assertThat(tla.getPassedTests())
        .extracting(ITestResult::getName)
        .containsExactlyInAnyOrder("quick", "later");
    assertThat(tla.getSkippedTests()).isEmpty();
  }

  /** With an {@code invocationTimeOut}, one result stands for all the invocations. */
  @Test(description = "GITHUB-3787")
  public void aMethodWithAnInvocationTimeOutGetsNoExtraSkip() {
    HeldSample.arm();
    TestListenerAdapter tla = new TestListenerAdapter();
    TestNG testng = create(suite(XmlSuite.ParallelMode.METHODS, 2, InvocationTimeOutSample.class));
    testng.addListener((ITestNGListener) tla);

    testng.run();

    assertThat(tla.getFailedTests()).extracting(ITestResult::getName).containsExactly("held");
    assertThat(tla.getPassedTests()).extracting(ITestResult::getName).containsExactly("repeat");
    assertThat(tla.getSkippedTests()).isEmpty();
  }

  /**
   * Two runs of one {@code @BeforeMethod} overlap. The end of the first one does not hide the
   * second one, which still runs: it fails with a time-out.
   */
  @Test(description = "GITHUB-3787")
  public void theEndOfOneRunOfAConfigurationMethodDoesNotHideAnotherRun() {
    HeldSample.arm();
    SharedSetUpSample.reset();
    TestListenerAdapter tla = new TestListenerAdapter();
    TestNG testng = create(suite(XmlSuite.ParallelMode.METHODS, 2, SharedSetUpSample.class));
    testng.addListener((ITestNGListener) tla);

    testng.run();

    assertThat(tla.getConfigurationFailures())
        .singleElement()
        .satisfies(
            result -> {
              assertThat(result.getName()).isEqualTo("setUp");
              assertThat(result.getThrowable()).isInstanceOf(ThreadTimeoutException.class);
            });
    assertThat(tla.getPassedTests()).hasSize(1);
    assertThat(tla.getSkippedTests()).hasSize(1);
  }

  /**
   * The constructor of a lazy {@code @Factory} instance ignores the interruption. The skips of the
   * instances do not wait for it, and do not create the instances that did not start.
   */
  @Test(description = "GITHUB-3787")
  public void aHeldLazyFactoryConstructorDoesNotHoldTheRun() throws IOException {
    HeldSample.arm();
    TestListenerAdapter tla = new TestListenerAdapter();
    TestNG testng = create(suite(XmlSuite.ParallelMode.INSTANCES, 1, HeldLazyFactorySample.class));
    testng.setOutputDirectory(Files.createTempDirectory("issue3787").toString());
    // The report of the failed tests reads the class of each skipped method.
    testng.addListener((ITestNGListener) new FailedReporter());
    testng.addListener((ITestNGListener) tla);

    long start = System.nanoTime();
    testng.run();
    long millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);

    assertThat(tla.getSkippedTests())
        .extracting(ITestResult::getName)
        .containsExactly("t", "t", "t");
    assertThat(tla.getSkippedTests())
        .allSatisfy(result -> assertThat(result.getInstance()).isNull());
    assertThat(HeldSample.returned.getCount()).as("the constructor still runs").isEqualTo(1);
    assertThat(millis).as("the run did not wait for the constructor").isLessThan(10_000);
  }

  /** The wait ends with the graph, also with a pool that ignores {@code shutdown()}. */
  @Test(description = "GITHUB-3787", timeOut = 20_000)
  public void aPoolThatNeverTerminatesDoesNotHoldTheRun() {
    TestListenerAdapter tla = new TestListenerAdapter();
    XmlSuite suite = createXmlSuite("issue3787-common-pool");
    suite.setParallel(XmlSuite.ParallelMode.METHODS);
    suite.setThreadCount(2);
    createXmlTest(suite, "t", QuickSample.class);
    TestNG testng = create(suite);
    testng.setExecutorServiceFactory(new CommonPoolFactory());
    testng.addListener((ITestNGListener) tla);

    testng.run();

    assertThat(tla.getPassedTests()).extracting(ITestResult::getName).containsExactly("quick");
    assertThat(testng.getStatus()).isZero();
  }

  /** A held method with no time-out of its own fails with the limit of the wait, not with 0. */
  @Test(description = "GITHUB-3787")
  public void aHeldGroupConfigurationMethodNamesTheLimit() {
    HeldSample.arm();
    TestListenerAdapter tla = new TestListenerAdapter();
    TestNG testng = create(suite(XmlSuite.ParallelMode.METHODS, 2, HeldGroupSetUpSample.class));
    testng.addListener((ITestNGListener) tla);

    testng.run();

    assertThat(tla.getConfigurationFailures())
        .singleElement()
        .satisfies(
            result -> {
              assertThat(result.getName()).isEqualTo("setUpGroup");
              assertThat(result.getThrowable())
                  .isInstanceOf(ThreadTimeoutException.class)
                  .hasMessageContaining("made no progress for 1250 ms");
            });
    assertThat(tla.getSkippedTests()).extracting(ITestResult::getName).containsExactly("a");
  }

  /**
   * Under {@code parallel="classes"}, one worker runs the methods of the class in turn. The methods
   * reported as not started do not run when the held method returns.
   */
  @Test(description = "GITHUB-3787")
  public void theMethodsReportedAsNotStartedNeverRun() throws InterruptedException {
    HeldSample.arm();
    HeldThenCountedSample.RUNS.set(0);
    TestListenerAdapter tla = new TestListenerAdapter();
    TestNG testng = create(suite(XmlSuite.ParallelMode.CLASSES, 2, HeldThenCountedSample.class));
    testng.addListener((ITestNGListener) tla);

    testng.run();
    HeldSample.release.countDown();
    assertThat(HeldSample.awaitWorkerEnd(10_000)).as("the held worker ended").isTrue();

    assertThat(tla.getSkippedTests())
        .extracting(ITestResult::getName)
        .containsExactlyInAnyOrder("quick", "later");
    assertThat(HeldThenCountedSample.RUNS).as("runs after the time-out").hasValue(0);
  }

  private static XmlSuite suite(XmlSuite.ParallelMode mode, int threadCount, Class<?> sample) {
    XmlSuite suite = createXmlSuite("issue3787-" + mode);
    suite.setParallel(mode);
    suite.setThreadCount(threadCount);
    suite.setTimeOut("1000");
    createXmlTest(suite, "t", sample);
    return suite;
  }
}
