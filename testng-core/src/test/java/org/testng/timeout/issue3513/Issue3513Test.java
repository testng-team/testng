package org.testng.timeout.issue3513;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.IMethodInstance;
import org.testng.IMethodInterceptor;
import org.testng.IReporter;
import org.testng.ISuite;
import org.testng.ISuiteListener;
import org.testng.ISuiteResult;
import org.testng.ITestContext;
import org.testng.ITestListener;
import org.testng.ITestNGListener;
import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.testng.internal.ExitCode;
import org.testng.internal.IConfiguration;
import org.testng.internal.concurrent.ThreadUtil;
import org.testng.internal.thread.ThreadTimeoutException;
import org.testng.listeners.samples.SetStatusListener;
import org.testng.listeners.samples.SetStatusSample;
import org.testng.reporters.FailedReporter;
import org.testng.reporters.RuntimeBehavior;
import org.testng.timeout.samples.issue3513.AfterMethodBlockedSample;
import org.testng.timeout.samples.issue3513.FastSample;
import org.testng.timeout.samples.issue3513.IgnoreInterruption;
import org.testng.timeout.samples.issue3513.InterceptorSample;
import org.testng.timeout.samples.issue3513.InterruptibleSample;
import org.testng.timeout.samples.issue3513.MixedDataProviderSample;
import org.testng.timeout.samples.issue3513.MixedInvocationSample;
import org.testng.timeout.samples.issue3513.ParallelMixedDataProviderSample;
import org.testng.timeout.samples.issue3513.StubbornSample;
import org.testng.xml.XmlSuite;
import test.SimpleBaseTest;

/**
 * Under {@code parallel="tests"}, {@code SuiteRunner} bounds each {@code <test>} with the suite
 * time-out through {@code invokeAll}. When that bound fires, a method that ignores interruption
 * keeps its worker running. {@code runTest} never records a result, and the run exits 0. The same
 * suite with {@code parallel="none"} reports the method as failed and exits 1.
 */
public class Issue3513Test extends SimpleBaseTest {

  /**
   * The time the {@code fast-test} beside each slow sample has to finish. The slow samples overrun
   * it for as long as the test holds them, so it bounds only the side that must win the race.
   */
  private static final long SUITE_TIME_OUT_MILLIS = 1_000L;

  /** How long a test waits for the held samples to return once it releases them. */
  private static final long DRAIN_MILLIS = 10_000L;

  @BeforeMethod
  public void armHolds() {
    IgnoreInterruption.arm();
  }

  /**
   * The {@code <test>} workers that the current test method started. The holds are static, so no
   * worker may still be running its methods once the method that started it ends: one that reached
   * {@code hold()} after the release would wait on the next method's latch.
   */
  private final List<TestFinishGate> workers = new CopyOnWriteArrayList<>();

  @AfterMethod(alwaysRun = true)
  public void releaseHolds() throws InterruptedException, TimeoutException {
    IgnoreInterruption.releaseAll(DRAIN_MILLIS);
    try {
      for (TestFinishGate gate : workers) {
        gate.await();
      }
    } finally {
      workers.clear();
    }
  }

  /**
   * Registers a listener that tells when every {@code <test>} of {@code suite} has finished its
   * methods.
   */
  private TestFinishGate track(TestNG testng, XmlSuite suite) {
    TestFinishGate gate = new TestFinishGate(suite.getTests().size());
    testng.addListener((ITestNGListener) gate);
    workers.add(gate);
    return gate;
  }

  @Test(description = "GITHUB-3513")
  public void aMethodThatIgnoresInterruptionIsReportedWhenParallelTestsTimesOut()
      throws IOException, InterruptedException, TimeoutException {
    File outputDir = createDirInTempDir("issue3513-stubborn");
    Run run =
        runParallelSuite(outputDir, "stubborn-test", StubbornSample.class, /* interceptor */ null);

    assertThat(run.testng.getStatus()).isEqualTo(ExitCode.FAILED);
    assertThat(run.tla.getPassedTests())
        .extracting(ITestResult::getName)
        .as(outcomes(run.tla))
        .containsExactly("fast");
    assertThat(run.tla.getFailedTests()).hasSize(1);
    ITestResult failed = run.tla.getFailedTests().get(0);
    assertThat(failed.getName()).isEqualTo("stubborn");
    assertThat(failed.getThrowable()).isInstanceOf(ThreadTimeoutException.class);
    assertReportsContainFailedMethod(outputDir, "stubborn", true);

    IgnoreInterruption.releaseAll(DRAIN_MILLIS);
    run.awaitEveryTestFinished();
    assertThat(run.tla.getPassedTests())
        .extracting(ITestResult::getName)
        .as(outcomes(run.tla))
        .containsExactly("fast");
    assertThat(run.tla.getFailedTests())
        .extracting(ITestResult::getName)
        .containsExactly("stubborn");
    assertThat(run.tla.getFailedTests().get(0).getThrowable())
        .isInstanceOf(ThreadTimeoutException.class);
  }

  @Test(description = "GITHUB-3785")
  public void aTimeOutFailureHasTheDateOfTheCallThatItStandsFor() throws IOException {
    File outputDir = createDirInTempDir("issue3785-stubborn");
    InvocationDates dates = new InvocationDates();
    Run run =
        runParallelSuite(
            outputDir, "stubborn-test", StubbornSample.class, /* interceptor */ null, dates);

    // The suite time-out reports the call that ignores interruption with a new failure. In
    // getAllInvokedMethods, that failure has the date of the call, as it had before GITHUB-3785.
    assertThat(run.suite.getAllInvokedMethods())
        .filteredOn(m -> "stubborn".equals(m.getTestMethod().getMethodName()))
        .singleElement()
        .satisfies(
            m -> {
              assertThat(m.getTestResult().getThrowable())
                  .isInstanceOf(ThreadTimeoutException.class);
              assertThat(m.getDate()).isEqualTo(dates.byMethod.get("stubborn"));
            });
  }

  @Test(description = "GITHUB-3513")
  public void anInterruptibleOverrunIsCountedWhenParallelTestsTimesOut() throws IOException {
    File outputDir = createDirInTempDir("issue3513-interruptible");
    Run run =
        runParallelSuite(outputDir, "slow-test", InterruptibleSample.class, /* interceptor */ null);

    assertThat(run.testng.getStatus()).isEqualTo(ExitCode.FAILED);
    assertThat(run.tla.getPassedTests())
        .extracting(ITestResult::getName)
        .as(outcomes(run.tla))
        .containsExactly("fast");
    assertThat(run.tla.getFailedTests()).extracting(ITestResult::getName).contains("interruptible");
    assertThat(run.suite.getResults()).containsKeys("slow-test", "fast-test");
    ITestContext slow = run.suite.getResults().get("slow-test").getTestContext();
    assertThat(slow.getFailedTests().size()).isEqualTo(1);
    assertThat(slow.getFailedTests().getAllResults())
        .extracting(ITestResult::getName)
        .contains("interruptible");
    assertReportsContainFailedMethod(outputDir, "interruptible", true);
  }

  @Test(description = "GITHUB-3513")
  public void unfinishedInvocationsAreReportedWhenParallelTestsTimesOut() throws IOException {
    File outputDir = createDirInTempDir("issue3513-invocations");
    Run run =
        runParallelSuite(
            outputDir, "mixed-test", MixedInvocationSample.class, /* interceptor */ null);

    assertThat(run.testng.getStatus()).isEqualTo(ExitCode.FAILED);
    assertThat(run.tla.getPassedTests())
        .extracting(ITestResult::getName)
        .as(outcomes(run.tla))
        .contains("fast", "mixedInvocations");
    List<ITestResult> mixedFailed =
        run.tla.getFailedTests().stream()
            .filter(r -> "mixedInvocations".equals(r.getName()))
            .collect(Collectors.toList());
    assertThat(mixedFailed).hasSize(1);
    assertThat(mixedFailed.get(0).getThrowable()).isInstanceOf(ThreadTimeoutException.class);
    assertReportsContainFailedMethod(outputDir, "mixedInvocations", false);
  }

  @Test(description = "GITHUB-3513")
  public void unfinishedDataProviderRowsAreReportedWhenParallelTestsTimesOut() throws IOException {
    File outputDir = createDirInTempDir("issue3513-dataprovider");
    Run run =
        runParallelSuite(
            outputDir, "mixed-test", MixedDataProviderSample.class, /* interceptor */ null);

    assertThat(run.testng.getStatus()).isEqualTo(ExitCode.FAILED);
    assertThat(run.tla.getPassedTests())
        .extracting(ITestResult::getName)
        .as(outcomes(run.tla))
        .contains("fast", "mixedRows");
    List<ITestResult> mixedFailed =
        run.tla.getFailedTests().stream()
            .filter(r -> "mixedRows".equals(r.getName()))
            .collect(Collectors.toList());
    assertThat(mixedFailed).hasSize(1);
    assertThat(mixedFailed.get(0).getThrowable()).isInstanceOf(ThreadTimeoutException.class);
    assertReportsContainFailedMethod(outputDir, "mixedRows", false);
  }

  @Test(description = "GITHUB-3513")
  public void interceptorDroppedMethodsAreNotReportedAsTimedOut() throws IOException {
    File outputDir = createDirInTempDir("issue3513-interceptor");
    IMethodInterceptor interceptor =
        (List<IMethodInstance> methods, ITestContext context) ->
            methods.stream()
                .filter(m -> !"dropped".equals(m.getMethod().getMethodName()))
                .collect(Collectors.toList());
    Run run = runParallelSuite(outputDir, "stubborn-test", InterceptorSample.class, interceptor);

    assertThat(run.testng.getStatus()).isEqualTo(ExitCode.FAILED);
    assertThat(run.tla.getPassedTests())
        .extracting(ITestResult::getName)
        .as(outcomes(run.tla))
        .containsExactly("fast");
    assertThat(run.tla.getFailedTests())
        .extracting(ITestResult::getName)
        .containsExactly("stubborn");
    assertThat(run.tla.getFailedTests()).extracting(ITestResult::getName).doesNotContain("dropped");
    assertReportsContainFailedMethod(outputDir, "stubborn", true);
  }

  @Test(description = "GITHUB-3513")
  public void aBlockedAfterMethodDoesNotInventATimeoutFailure()
      throws InterruptedException, TimeoutException {
    File outputDir = createDirInTempDir("issue3513-after-method");
    Run run =
        runParallelSuite(
            outputDir, "after-test", AfterMethodBlockedSample.class, /* interceptor */ null);

    // The time-out stops the <test> in its @AfterMethod: the run fails, with no failed test.
    assertThat(run.testng.getStatus()).isEqualTo(ExitCode.FAILED);
    assertThat(run.tla.getPassedTests())
        .extracting(ITestResult::getName)
        .as(outcomes(run.tla))
        .contains("fast", "recorded");
    assertThat(run.tla.getFailedTests()).isEmpty();

    IgnoreInterruption.releaseAll(DRAIN_MILLIS);
    run.awaitEveryTestFinished();
    assertThat(run.testng.getStatus()).isEqualTo(ExitCode.FAILED);
    assertThat(run.tla.getPassedTests())
        .extracting(ITestResult::getName)
        .as(outcomes(run.tla))
        .contains("fast", "recorded");
    assertThat(run.tla.getFailedTests()).isEmpty();
  }

  /**
   * No method starts before the suite time-out, so the timeout failures are the only results of the
   * run. They must still make it fail, rather than report that it found no tests.
   */
  @Test(description = "GITHUB-3772")
  public void aSuiteWhoseEveryMethodTimesOutExitsAsFailed() {
    File outputDir = createDirInTempDir("issue3772-nothing-started");
    XmlSuite suite = createXmlSuite("issue3772");
    suite.setParallel(XmlSuite.ParallelMode.TESTS);
    suite.setThreadCount(2);
    suite.setTimeOut(Long.toString(SUITE_TIME_OUT_MILLIS));
    createXmlTest(suite, "mixed-test", MixedInvocationSample.class);
    createXmlTest(suite, "fast-test", FastSample.class);

    TestNG testng = create(suite);
    track(testng, suite);
    testng.setUseDefaultListeners(true);
    testng.setOutputDirectory(outputDir.getAbsolutePath());
    TestListenerAdapter tla = new TestListenerAdapter();
    BlockingTestStartListener blocking = new BlockingTestStartListener();
    testng.addListener((ITestNGListener) tla);
    testng.addListener((ITestNGListener) blocking);
    try {
      testng.run();

      assertThat(tla.getPassedTests()).isEmpty();
      // No method started, so none failed: each one is skipped, and the time-out is the cause.
      assertThat(tla.getFailedTests()).isEmpty();
      assertThat(tla.getSkippedTests())
          .extracting(ITestResult::getName)
          .containsExactlyInAnyOrder("mixedInvocations", "mixedInvocations", "fast");
      assertThat(tla.getSkippedTests())
          .extracting(ITestResult::getThrowable)
          .allMatch(ThreadTimeoutException.class::isInstance);
      assertThat(ExitCode.hasFailure(testng.getStatus())).isTrue();
    } finally {
      blocking.release.countDown();
    }
  }

  /**
   * A listener admitted before the freeze may finish after it. Timeout finalization must not wait
   * for that callback.
   */
  @Test(description = "GITHUB-3513")
  public void aBlockingListenerDoesNotDelayTimeoutFinalization() throws Exception {
    File outputDir = createDirInTempDir("issue3513-blocking-listener");
    XmlSuite suite = createXmlSuite("issue3513");
    suite.setParallel(XmlSuite.ParallelMode.TESTS);
    suite.setThreadCount(2);
    suite.setTimeOut(Long.toString(SUITE_TIME_OUT_MILLIS));
    createXmlTest(suite, "stubborn-test", StubbornSample.class);
    createXmlTest(suite, "fast-test", FastSample.class);

    TestNG testng = create(suite);
    track(testng, suite);
    testng.setUseDefaultListeners(true);
    testng.setOutputDirectory(outputDir.getAbsolutePath());
    BlockingStartListener blocking = new BlockingStartListener();
    TimeoutFailureGate gate = new TimeoutFailureGate();
    testng.addListener((ITestNGListener) blocking);
    testng.addListener((ITestNGListener) gate);

    Thread runner = new Thread(testng::run, "issue3513-blocking-listener");
    runner.start();
    try {
      assertThat(blocking.entered.await(5, TimeUnit.SECONDS)).isTrue();
      assertThat(gate.stubbornFailed.await(SUITE_TIME_OUT_MILLIS + 2_000, TimeUnit.MILLISECONDS))
          .isTrue();
      assertThat(gate.stubborn.getThrowable()).isInstanceOf(ThreadTimeoutException.class);
      assertThat(gate.stubborn.getStatus()).isEqualTo(ITestResult.SKIP);
    } finally {
      blocking.release.countDown();
      runner.join(10_000);
    }
  }

  /**
   * A terminal listener admitted before freeze may finish after it. The same invocation must not
   * also get a synthetic timeout failure.
   */
  @Test(description = "GITHUB-3513")
  public void aBlockingOnTestSuccessDoesNotAlsoPublishATimeoutFailure() throws Exception {
    File outputDir = createDirInTempDir("issue3513-blocking-success");
    XmlSuite suite = createXmlSuite("issue3513");
    suite.setParallel(XmlSuite.ParallelMode.TESTS);
    suite.setThreadCount(2);
    suite.setTimeOut(Long.toString(SUITE_TIME_OUT_MILLIS));
    createXmlTest(suite, "fast-test", FastSample.class);
    createXmlTest(suite, "stubborn-test", StubbornSample.class);

    TestNG testng = create(suite);
    track(testng, suite);
    testng.setUseDefaultListeners(true);
    testng.setOutputDirectory(outputDir.getAbsolutePath());
    BlockingSuccessListener blocking = new BlockingSuccessListener();
    TimeoutFailureGate gate = new TimeoutFailureGate();
    TestListenerAdapter tla = new TestListenerAdapter();
    testng.addListener((ITestNGListener) blocking);
    testng.addListener((ITestNGListener) gate);
    testng.addListener((ITestNGListener) tla);

    Thread runner = new Thread(testng::run, "issue3513-blocking-success");
    runner.start();
    try {
      assertThat(blocking.entered.await(5, TimeUnit.SECONDS)).isTrue();
      assertThat(gate.stubbornFailed.await(SUITE_TIME_OUT_MILLIS + 2_000, TimeUnit.MILLISECONDS))
          .isTrue();
      assertThat(blocking.statuses).containsExactly(ITestResult.SUCCESS);
    } finally {
      blocking.release.countDown();
      runner.join(10_000);
    }

    assertThat(blocking.statuses).containsExactly(ITestResult.SUCCESS);
    assertThat(tla.getPassedTests())
        .extracting(ITestResult::getName)
        .as(outcomes(tla))
        .contains("fast");
    assertThat(tla.getFailedTests()).extracting(ITestResult::getName).doesNotContain("fast");
  }

  /**
   * A terminal result admitted before freeze must still appear in the reports if its listener is
   * still blocked. Timeout finalization and report generation must not drop it or invent a second
   * outcome.
   */
  @Test(description = "GITHUB-3513")
  public void aBlockingOnTestSuccessStillAppearsInReports() throws Exception {
    File outputDir = createDirInTempDir("issue3513-blocking-success-reports");
    XmlSuite suite = createXmlSuite("issue3513");
    suite.setParallel(XmlSuite.ParallelMode.TESTS);
    suite.setThreadCount(2);
    suite.setTimeOut(Long.toString(SUITE_TIME_OUT_MILLIS));
    createXmlTest(suite, "fast-test", FastSample.class);
    createXmlTest(suite, "stubborn-test", StubbornSample.class);

    TestNG testng = create(suite);
    track(testng, suite);
    testng.setUseDefaultListeners(true);
    testng.setOutputDirectory(outputDir.getAbsolutePath());
    BlockingSuccessListener blocking = new BlockingSuccessListener();
    TimeoutFailureGate gate = new TimeoutFailureGate();
    ReportSnapshot snapshot = new ReportSnapshot();
    testng.addListener((ITestNGListener) blocking);
    testng.addListener((ITestNGListener) gate);
    testng.addListener((ITestNGListener) snapshot);

    Thread runner = new Thread(testng::run, "issue3513-blocking-success-reports");
    runner.start();
    try {
      assertThat(blocking.entered.await(5, TimeUnit.SECONDS)).isTrue();
      assertThat(gate.stubbornFailed.await(SUITE_TIME_OUT_MILLIS + 2_000, TimeUnit.MILLISECONDS))
          .isTrue();
      assertThat(snapshot.generated.await(10, TimeUnit.SECONDS)).isTrue();
      runner.join(10_000);
      assertThat(runner.isAlive()).isFalse();
      assertThat(blocking.release.getCount()).isEqualTo(1L);
      assertThat(snapshot.passedNames).containsExactly("fast");
      assertThat(snapshot.failedNames).contains("stubborn").doesNotContain("fast");
      assertReportsContainPassedMethod(outputDir, "fast");
      assertReportsContainFailedMethod(outputDir, "stubborn", true);
    } finally {
      blocking.release.countDown();
      runner.join(10_000);
    }

    assertThat(snapshot.passedNames).containsExactly("fast");
    assertThat(snapshot.failedNames).contains("stubborn").doesNotContain("fast");
  }

  /**
   * A terminal listener may change {@code ITestResult} status. The context must keep the result
   * only in the category that matches that new status.
   */
  @Test(description = "GITHUB-895")
  public void aListenerStatusChangeKeepsTheResultOnlyInTheNewCategory() {
    XmlSuite suite = createXmlSuite("github-895");
    createXmlTest(suite, "set-status", SetStatusSample.class);
    TestNG testng = create(suite);
    SetStatusListener listener = new SetStatusListener();
    testng.addListener((ITestNGListener) listener);
    testng.run();

    ITestContext context = listener.getContext();
    assertThat(context.getFailedTests().size()).isEqualTo(0);
    assertThat(context.getFailedButWithinSuccessPercentageTests().size()).isEqualTo(0);
    assertThat(context.getSkippedTests().size()).isEqualTo(0);
    assertThat(context.getPassedTests().size()).isEqualTo(1);
    assertThat(context.getPassedTests().getAllResults())
        .extracting(ITestResult::getStatus)
        .containsExactly(ITestResult.SUCCESS);
  }

  /**
   * Parallel data-provider rows share one method. Finishing the fast row must not drop the slow row
   * from timeout accounting.
   */
  @Test(description = "GITHUB-3513")
  public void concurrentInvocationsLeaveInFlightAccountingOnce() throws IOException {
    File outputDir = createDirInTempDir("issue3513-parallel-dp");
    XmlSuite suite = createXmlSuite("issue3513");
    suite.setParallel(XmlSuite.ParallelMode.TESTS);
    suite.setThreadCount(2);
    suite.setTimeOut(Long.toString(SUITE_TIME_OUT_MILLIS));
    suite.setDataProviderThreadCount(2);
    createXmlTest(suite, "mixed-test", ParallelMixedDataProviderSample.class);
    createXmlTest(suite, "fast-test", FastSample.class);

    TestNG testng = create(suite);
    track(testng, suite);
    testng.setUseDefaultListeners(true);
    testng.setOutputDirectory(outputDir.getAbsolutePath());
    testng.setDataProviderThreadCount(2);
    TestListenerAdapter tla = new TestListenerAdapter();
    testng.addListener((ITestNGListener) tla);
    testng.run();

    assertThat(testng.getStatus()).isEqualTo(ExitCode.FAILED);
    assertThat(tla.getPassedTests())
        .extracting(ITestResult::getName)
        .as(outcomes(tla))
        .contains("fast", "mixedRows");
    List<ITestResult> mixedFailed =
        tla.getFailedTests().stream()
            .filter(r -> "mixedRows".equals(r.getName()))
            .collect(Collectors.toList());
    assertThat(mixedFailed).hasSize(1);
    assertThat(mixedFailed.get(0).getThrowable()).isInstanceOf(ThreadTimeoutException.class);
  }

  @Test
  public void threadUtilExecuteKeepsVoidReturnType() throws NoSuchMethodException {
    assertThat(
            ThreadUtil.class
                .getMethod(
                    "execute",
                    IConfiguration.class,
                    String.class,
                    List.class,
                    int.class,
                    long.class)
                .getReturnType())
        .isEqualTo(void.class);
  }

  /**
   * Names every result of the run with its status and throwable, so that a failed assertion on
   * {@code fast} says whether it was cut by the suite time-out or not reported at all.
   */
  private static String outcomes(TestListenerAdapter tla) {
    StringBuilder sb = new StringBuilder("results of the run:");
    tla.getPassedTests().forEach(r -> sb.append(" passed ").append(r.getName()).append(';'));
    tla.getSkippedTests().forEach(r -> sb.append(" skipped ").append(r.getName()).append(';'));
    tla.getFailedTests()
        .forEach(
            r ->
                sb.append(" failed ")
                    .append(r.getName())
                    .append(" (")
                    .append(
                        r.getThrowable() == null
                            ? "no throwable"
                            : r.getThrowable().getClass().getSimpleName())
                    .append(");"));
    return sb.toString();
  }

  private Run runParallelSuite(
      File outputDir,
      String slowTestName,
      Class<?> slowSample,
      IMethodInterceptor interceptor,
      ITestNGListener... listeners) {
    XmlSuite suite = createXmlSuite("issue3513");
    suite.setParallel(XmlSuite.ParallelMode.TESTS);
    suite.setThreadCount(2);
    suite.setTimeOut(Long.toString(SUITE_TIME_OUT_MILLIS));
    createXmlTest(suite, slowTestName, slowSample);
    createXmlTest(suite, "fast-test", FastSample.class);

    TestNG testng = create(suite);
    testng.setUseDefaultListeners(true);
    testng.setOutputDirectory(outputDir.getAbsolutePath());
    if (interceptor != null) {
      testng.setMethodInterceptor(interceptor);
    }
    TestListenerAdapter tla = new TestListenerAdapter();
    testng.addListener((ITestNGListener) tla);
    SuiteHolder holder = new SuiteHolder();
    testng.addListener((ITestNGListener) holder);
    for (ITestNGListener listener : listeners) {
      testng.addListener(listener);
    }
    TestFinishGate finished = track(testng, suite);
    testng.run();
    return new Run(testng, tla, holder.suite, finished);
  }

  private static void assertReportsContainFailedMethod(
      File outputDir, String methodName, boolean failedXml) throws IOException {
    File results = new File(outputDir, RuntimeBehavior.FILE_NAME);
    assertThat(results).exists();
    assertThat(Files.readString(results.toPath()))
        .contains("name=\"" + methodName + "\"")
        .contains("status=\"FAIL\"");
    if (failedXml) {
      File failed = new File(outputDir, FailedReporter.TESTNG_FAILED_XML);
      assertThat(failed).exists();
      assertThat(Files.readString(failed.toPath())).contains(methodName);
    }
  }

  private static void assertReportsContainPassedMethod(File outputDir, String methodName)
      throws IOException {
    File results = new File(outputDir, RuntimeBehavior.FILE_NAME);
    assertThat(results).exists();
    assertThat(Files.readString(results.toPath()))
        .contains("name=\"" + methodName + "\"")
        .contains("status=\"PASS\"");
  }

  private static final class Run {
    private final TestNG testng;
    private final TestListenerAdapter tla;
    private final ISuite suite;
    private final TestFinishGate finished;

    private Run(TestNG testng, TestListenerAdapter tla, ISuite suite, TestFinishGate finished) {
      this.testng = testng;
      this.tla = tla;
      this.suite = suite;
      this.finished = finished;
    }

    /**
     * Waits until every {@code <test>} has finished its methods, past the result that the released
     * sample hands back to TestNG. A late result would be recorded by then.
     */
    private void awaitEveryTestFinished() throws InterruptedException {
      finished.await();
    }
  }

  /**
   * Counts {@code onFinish(ITestContext)}. A {@code <test>} worker calls it after its last method,
   * so it also comes after a worker that the suite time-out left running, once that worker is past
   * its methods. It does not mark the end of the thread: {@code TestRunner} still notifies the
   * other listeners and clears its method caches after it, none of which touches the holds or the
   * results that these tests read.
   */
  private static final class TestFinishGate implements ITestListener {
    private final CountDownLatch latch;

    private TestFinishGate(int tests) {
      latch = new CountDownLatch(tests);
    }

    @Override
    public void onFinish(ITestContext context) {
      latch.countDown();
    }

    private void await() throws InterruptedException {
      assertThat(latch.await(DRAIN_MILLIS, TimeUnit.MILLISECONDS))
          .as("every <test> finished its methods after the release")
          .isTrue();
    }
  }

  /** Keeps the date that the invoked-method listeners get for each method. */
  private static final class InvocationDates implements IInvokedMethodListener {
    private final Map<String, Long> byMethod = new ConcurrentHashMap<>();

    @Override
    public void beforeInvocation(IInvokedMethod method, ITestResult testResult) {
      byMethod.put(method.getTestMethod().getMethodName(), method.getDate());
    }
  }

  private static final class SuiteHolder implements ISuiteListener {
    private ISuite suite;

    @Override
    public void onFinish(ISuite suite) {
      this.suite = suite;
    }
  }

  /**
   * Parks in {@code onTestSuccess} across the suite time-out. Records every terminal outcome for
   * {@code fast}.
   */
  private static final class BlockingSuccessListener implements ITestListener {
    private final CountDownLatch entered = new CountDownLatch(1);
    private final CountDownLatch release = new CountDownLatch(1);
    private final List<Integer> statuses = new CopyOnWriteArrayList<>();

    @Override
    public void onTestSuccess(ITestResult result) {
      if (!"fast".equals(result.getName())) {
        return;
      }
      statuses.add(result.getStatus());
      entered.countDown();
      long end = System.currentTimeMillis() + 10_000;
      while (release.getCount() > 0 && System.currentTimeMillis() < end) {
        try {
          release.await(50, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
          // Keep the callback open across suite cancellation.
        }
      }
    }

    @Override
    public void onTestFailure(ITestResult result) {
      if (!"fast".equals(result.getName())) {
        return;
      }
      statuses.add(result.getStatus());
    }
  }

  /**
   * Parks every {@code <test>} in {@code onStart} across the suite time-out, so that no method
   * starts before it. Ignores interruption, as a stubborn method does.
   */
  private static final class BlockingTestStartListener implements ITestListener {
    private final CountDownLatch release = new CountDownLatch(1);

    @Override
    public void onStart(ITestContext context) {
      long end = System.currentTimeMillis() + 10_000;
      while (release.getCount() > 0 && System.currentTimeMillis() < end) {
        try {
          release.await(50, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
          // Keep the <test> parked across suite cancellation.
        }
      }
    }
  }

  /** Parks in {@code onTestStart} so timeout finalization cannot wait on this callback. */
  private static final class BlockingStartListener implements ITestListener {
    private final CountDownLatch entered = new CountDownLatch(1);
    private final CountDownLatch release = new CountDownLatch(1);

    @Override
    public void onTestStart(ITestResult result) {
      if (!"stubborn".equals(result.getName())) {
        return;
      }
      entered.countDown();
      // Ignore the interruption from the time-out: the method must not start before the freeze.
      long end = System.currentTimeMillis() + 10_000;
      while (release.getCount() > 0 && System.currentTimeMillis() < end) {
        try {
          release.await(50, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
          // Keep onTestStart parked across suite cancellation.
        }
      }
    }
  }

  /**
   * Opens when {@code stubborn} gets the result of the time-out: a failure when the method ran, a
   * skip when it did not start.
   */
  private static final class TimeoutFailureGate implements ITestListener {
    private final CountDownLatch stubbornFailed = new CountDownLatch(1);
    private volatile ITestResult stubborn;

    @Override
    public void onTestFailure(ITestResult result) {
      record(result);
    }

    @Override
    public void onTestSkipped(ITestResult result) {
      record(result);
    }

    private void record(ITestResult result) {
      if (!"stubborn".equals(result.getName())) {
        return;
      }
      stubborn = result;
      stubbornFailed.countDown();
    }
  }

  /**
   * Captures suite result maps when reporters run. That is the window after freeze and before a
   * blocked terminal listener returns.
   */
  private static final class ReportSnapshot implements IReporter {
    private final CountDownLatch generated = new CountDownLatch(1);
    private final List<String> passedNames = new CopyOnWriteArrayList<>();
    private final List<String> failedNames = new CopyOnWriteArrayList<>();

    @Override
    public void generateReport(
        List<XmlSuite> xmlSuites, List<ISuite> suites, String outputDirectory) {
      for (ISuite suite : suites) {
        for (ISuiteResult result : suite.getResults().values()) {
          ITestContext context = result.getTestContext();
          for (ITestResult passed : context.getPassedTests().getAllResults()) {
            passedNames.add(passed.getName());
          }
          for (ITestResult failed : context.getFailedTests().getAllResults()) {
            failedNames.add(failed.getName());
          }
        }
      }
      generated.countDown();
    }
  }
}
