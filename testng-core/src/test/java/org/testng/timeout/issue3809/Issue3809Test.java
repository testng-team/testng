package org.testng.timeout.issue3809;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.testng.IInvokedMethod;
import org.testng.ISuite;
import org.testng.ISuiteListener;
import org.testng.ITestContext;
import org.testng.ITestListener;
import org.testng.ITestNGListener;
import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;
import org.testng.internal.ExitCode;
import org.testng.internal.RuntimeBehavior;
import org.testng.internal.thread.ThreadTimeoutException;
import org.testng.timeout.samples.issue3809.PooledDataHeldSample;
import org.testng.timeout.samples.issue3809.PooledFailedThenHeldSample;
import org.testng.timeout.samples.issue3809.PooledHeldNoTimeOutSample;
import org.testng.timeout.samples.issue3809.PooledHeldSample;
import org.testng.timeout.samples.issue3809.PooledHeldSetUpSample;
import org.testng.timeout.samples.issue3809.PooledHugeTimeOutSample;
import org.testng.timeout.samples.issue3809.PooledPercentageSample;
import org.testng.timeout.samples.issue3809.PooledRetriedHeldSample;
import org.testng.timeout.samples.issue3809.PooledShortSample;
import org.testng.timeout.samples.issue3809.PooledSleepSample;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;
import test.SimpleBaseTest;

/**
 * A method with an {@code invocationCount}, a {@code threadPoolSize} and a {@code timeOut} runs its
 * invocations on a pool. Each invocation gets a result, also when the time-out stops the pool.
 */
public class Issue3809Test extends SimpleBaseTest {

  @AfterMethod(alwaysRun = true)
  public void releaseHold() throws InterruptedException {
    assertThat(PooledHeldSample.releaseAndAwait(10_000)).as("the held invocations ended").isTrue();
  }

  /** Each invocation runs out of its own time-out, and fails. None is lost. */
  @Test(description = "GITHUB-3809")
  public void eachInvocationThatRunsOutOfItsTimeOutFails() {
    TestListenerAdapter tla = new TestListenerAdapter();
    TestNG testng = create(PooledSleepSample.class);
    testng.addListener((ITestNGListener) tla);

    testng.run();

    assertThat(tla.getFailedTests())
        .hasSize(4)
        .allSatisfy(
            result -> assertThat(result.getThrowable()).isInstanceOf(ThreadTimeoutException.class));
    assertThat(tla.getSkippedTests()).isEmpty();
    assertThat(testng.getStatus()).isEqualTo(ExitCode.FAILED);
  }

  /** Each invocation ends within its time-out, so each one passes, whatever the thread count. */
  @Test(description = "GITHUB-3809")
  public void invocationsThatEachEndInTimeAllPass() {
    TestListenerAdapter tla = new TestListenerAdapter();
    TestNG testng = create(PooledShortSample.class);
    testng.addListener((ITestNGListener) tla);

    testng.run();

    assertThat(tla.getPassedTests()).hasSize(6);
    assertThat(tla.getFailedTests()).isEmpty();
    assertThat(testng.getStatus()).isZero();
  }

  /**
   * The invocations ignore the interrupt. The running ones fail with a time-out, the others are
   * skipped, and the run does not wait for them.
   */
  @Test(description = "GITHUB-3809")
  public void invocationsThatIgnoreTheInterruptAreReported() {
    PooledHeldSample.arm();
    TestListenerAdapter tla = new TestListenerAdapter();
    TestNG testng = create(PooledHeldSample.class);
    testng.addListener((ITestNGListener) tla);

    long start = System.nanoTime();
    testng.run();
    long millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);

    assertThat(tla.getFailedTests())
        .hasSize(2)
        .allSatisfy(
            result -> assertThat(result.getThrowable()).isInstanceOf(ThreadTimeoutException.class));
    assertThat(tla.getSkippedTests()).hasSize(2);
    assertThat(tla.getPassedTests()).isEmpty();
    assertThat(testng.getStatus()).isEqualTo(ExitCode.FAILED | ExitCode.SKIPPED);
    assertThat(millis).as("the run did not wait for the held invocations").isLessThan(10_000);
  }

  /** A held invocation that returns after the stop adds no second result. */
  @Test(description = "GITHUB-3809")
  public void aHeldInvocationThatReturnsLateAddsNoResult() throws InterruptedException {
    PooledHeldSample.arm();
    TestListenerAdapter tla = new TestListenerAdapter();
    TestNG testng = create(PooledHeldSample.class);
    testng.addListener((ITestNGListener) tla);

    testng.run();
    assertThat(PooledHeldSample.releaseAndAwait(10_000)).as("the held invocations ended").isTrue();

    assertThat(tla.getFailedTests()).hasSize(2);
    assertThat(tla.getSkippedTests()).hasSize(2);
    assertThat(tla.getPassedTests()).isEmpty();
  }

  /**
   * In memory-friendly mode, a result holds a copy of its method. A late result of a stopped
   * invocation still adds nothing to the results of the {@code <test>}.
   */
  @Test(description = "GITHUB-3809")
  public void aLateResultAddsNothingInMemoryFriendlyMode() throws InterruptedException {
    PooledHeldSample.arm();
    ContextCapture capture = new ContextCapture();
    TestNG testng = create(PooledHeldSample.class);
    testng.addListener((ITestNGListener) capture);

    System.setProperty(RuntimeBehavior.MEMORY_FRIENDLY_MODE, "true");
    try {
      testng.run();
    } finally {
      System.clearProperty(RuntimeBehavior.MEMORY_FRIENDLY_MODE);
    }
    assertThat(PooledHeldSample.releaseAndAwait(10_000)).as("the held invocations ended").isTrue();

    ITestContext context = capture.contexts.get(0);
    assertThat(context.getFailedTests().size()).isEqualTo(2);
    assertThat(context.getSkippedTests().size()).isEqualTo(2);
    assertThat(context.getPassedTests().size()).isZero();
  }

  /**
   * The retry of each invocation is still running when the time-out stops the pool. The skip of the
   * first attempt does not end the invocation: its retry fails with a time-out.
   */
  @Test(description = "GITHUB-3809")
  public void aStoppedRetryFails() {
    PooledRetriedHeldSample.arm();
    TestListenerAdapter tla = new TestListenerAdapter();
    TestNG testng = create(PooledRetriedHeldSample.class);
    testng.addListener((ITestNGListener) tla);

    testng.run();

    assertThat(tla.getSkippedTests())
        .hasSize(2)
        .allSatisfy(r -> assertThat(r.wasRetried()).isTrue());
    assertThat(tla.getFailedTests())
        .hasSize(2)
        .allSatisfy(
            result -> assertThat(result.getThrowable()).isInstanceOf(ThreadTimeoutException.class));
    assertThat(testng.getStatus() & ExitCode.FAILED).isEqualTo(ExitCode.FAILED);
  }

  /** A started invocation that the time-out stops keeps the date of its call. */
  @Test(description = "GITHUB-3809")
  public void aStoppedInvocationKeepsTheDateOfItsCall() {
    PooledHeldSample.arm();
    ContextCapture capture = new ContextCapture();
    TestNG testng = create(PooledHeldSample.class);
    testng.addListener((ITestNGListener) capture);

    testng.run();

    List<IInvokedMethod> failed = new ArrayList<>();
    for (IInvokedMethod invoked : capture.suites.get(0).getAllInvokedMethods()) {
      if (invoked.getTestResult().getStatus() == ITestResult.FAILURE) {
        failed.add(invoked);
      }
    }
    assertThat(failed)
        .hasSize(2)
        .allSatisfy(
            invoked ->
                assertThat(invoked.getDate())
                    .as("the date of the call, before the time-out of 300 ms")
                    .isLessThanOrEqualTo(invoked.getTestResult().getEndMillis() - 300));
  }

  /**
   * The first row of each invocation passes, and the time-out stops the second. The pass of the
   * first row does not end the invocation: the second row fails with a time-out.
   */
  @Test(description = "GITHUB-3809")
  public void aStoppedRowAfterAPassedRowFails() {
    PooledHeldSample.arm();
    TestListenerAdapter tla = new TestListenerAdapter();
    TestNG testng = create(PooledDataHeldSample.class);
    testng.addListener((ITestNGListener) tla);

    testng.run();

    assertThat(tla.getPassedTests()).hasSize(2);
    assertThat(tla.getFailedTests())
        .hasSize(2)
        .allSatisfy(
            result -> assertThat(result.getThrowable()).isInstanceOf(ThreadTimeoutException.class));
  }

  /** The failure of a stopped invocation counts against the successPercentage. */
  @Test(description = "GITHUB-3809")
  public void aStoppedInvocationCountsAgainstTheSuccessPercentage() {
    PooledHeldSample.arm();
    PooledPercentageSample.calls.set(0);
    TestListenerAdapter tla = new TestListenerAdapter();
    TestNG testng = create(PooledPercentageSample.class);
    testng.addListener((ITestNGListener) tla);

    testng.run();

    assertThat(tla.getPassedTests()).hasSize(3);
    assertThat(tla.getFailedButWithinSuccessPercentageTests()).hasSize(1);
    assertThat(tla.getFailedTests()).isEmpty();
    assertThat(testng.getStatus() & ExitCode.FAILED).isZero();
  }

  /**
   * The failure of an invocation reaches the count after the time-out of the pool reported the
   * invocation. The failure counts once, in the replacement: the late failure neither counts nor
   * adds a result.
   */
  @Test(description = "GITHUB-3809")
  public void aFailureAfterTheTakeOverCountsOnce() throws InterruptedException {
    PooledHeldSample.arm();
    PooledFailedThenHeldSample.calls.set(0);
    TestListenerAdapter tla = new TestListenerAdapter();
    TestNG testng = create(PooledFailedThenHeldSample.class);
    testng.addListener((ITestNGListener) tla);
    testng.addListener(new PooledFailedThenHeldSample.HoldTheFailure());

    testng.run();
    assertThat(PooledHeldSample.releaseAndAwait(10_000)).as("the held invocation ended").isTrue();

    assertThat(tla.getPassedTests()).hasSize(1);
    assertThat(tla.getFailedButWithinSuccessPercentageTests())
        .singleElement()
        .satisfies(
            result -> assertThat(result.getThrowable()).isInstanceOf(ThreadTimeoutException.class));
    assertThat(tla.getFailedTests()).isEmpty();
    assertThat(tla.getSkippedTests()).isEmpty();
    assertThat(testng.getStatus() & ExitCode.FAILED).isZero();
  }

  /** A @BeforeMethod that the time-out stops does not make its test method fail: it is skipped. */
  @Test(description = "GITHUB-3809")
  public void aStoppedBeforeMethodSkipsItsTestMethod() {
    PooledHeldSample.arm();
    TestListenerAdapter tla = new TestListenerAdapter();
    TestNG testng = create(PooledHeldSetUpSample.class);
    testng.addListener((ITestNGListener) tla);

    testng.run();

    assertThat(tla.getFailedTests()).isEmpty();
    assertThat(tla.getSkippedTests()).hasSize(2);
  }

  /** The time-out of the suite stops the pool. Each invocation gets one result, no more. */
  @Test(description = "GITHUB-3809")
  public void theSuiteTimeOutGivesOneResultForEachInvocation() {
    PooledHeldSample.arm();
    ContextCapture capture = new ContextCapture();
    XmlSuite suite = pooledSuite(XmlSuite.ParallelMode.TESTS, 2);
    suite.setTimeOut("1000");
    TestNG testng = create(suite);
    testng.addListener((ITestNGListener) capture);

    testng.run();

    ITestContext context = capture.contexts.get(0);
    int results =
        context.getPassedTests().size()
            + context.getFailedTests().size()
            + context.getSkippedTests().size();
    assertThat(results).isEqualTo(4);
  }

  /**
   * The XML time-out of the {@code <test>} stops the pool in parallel mode. The running invocations
   * fail, the others are skipped.
   */
  @Test(description = "GITHUB-3809")
  public void theTestTimeOutFailsTheRunningInvocations() {
    PooledHeldSample.arm();
    TestListenerAdapter tla = new TestListenerAdapter();
    XmlSuite suite = pooledSuite(XmlSuite.ParallelMode.METHODS, 2);
    suite.getTests().get(0).setTimeOut(300);
    TestNG testng = create(suite);
    testng.addListener((ITestNGListener) tla);

    testng.run();

    assertThat(tla.getFailedTests()).hasSize(2);
    assertThat(tla.getSkippedTests()).hasSize(2);
  }

  private static XmlSuite pooledSuite(XmlSuite.ParallelMode parallel, int threadCount) {
    XmlSuite suite = new XmlSuite();
    suite.setName("suite");
    suite.setParallel(parallel);
    suite.setThreadCount(threadCount);
    XmlTest test = new XmlTest(suite);
    test.setName("test");
    test.setXmlClasses(
        Collections.singletonList(new XmlClass(PooledHeldNoTimeOutSample.class.getName())));
    return suite;
  }

  /** A time-out of the pool that exceeds a long does not stop the pool at once. */
  @Test(description = "GITHUB-3809")
  public void aHugeTimeOutDoesNotOverflow() {
    TestListenerAdapter tla = new TestListenerAdapter();
    TestNG testng = create(PooledHugeTimeOutSample.class);
    testng.addListener((ITestNGListener) tla);

    testng.run();

    assertThat(tla.getPassedTests()).hasSize(4);
    assertThat(tla.getFailedTests()).isEmpty();
    assertThat(tla.getSkippedTests()).isEmpty();
  }

  /**
   * A listener throws on each result of a stopped invocation. Each stopped invocation still gets
   * its result, and the run ends normally.
   */
  @Test(description = "GITHUB-3809")
  public void aListenerThatThrowsLosesNoResult() {
    PooledHeldSample.arm();
    ContextCapture capture = new ContextCapture();
    TestNG testng = create(PooledHeldSample.class);
    testng.addListener((ITestNGListener) capture);
    testng.addListener((ITestNGListener) new ThrowingOnFailure());

    // TestNG logs the exception, as when the listener throws on a pool thread, and the run goes on.
    testng.run();

    ITestContext context = capture.contexts.get(0);
    assertThat(context.getFailedTests().size()).isEqualTo(2);
    assertThat(context.getSkippedTests().size()).isEqualTo(2);
  }

  /**
   * A listener throws the same {@code Error} on each result of a stopped invocation. Each stopped
   * invocation still gets its result.
   */
  @Test(description = "GITHUB-3809")
  public void aListenerThatThrowsOneErrorLosesNoResult() {
    PooledHeldSample.arm();
    ContextCapture capture = new ContextCapture();
    TestNG testng = create(PooledHeldSample.class);
    testng.addListener((ITestNGListener) capture);
    testng.addListener((ITestNGListener) new ThrowingOneError());

    testng.run();

    ITestContext context = capture.contexts.get(0);
    assertThat(context.getFailedTests().size()).isEqualTo(2);
    assertThat(context.getSkippedTests().size()).isEqualTo(2);
  }

  /**
   * An interrupt of the wait for the pool is not a time-out: each stopped invocation is skipped.
   */
  @Test(description = "GITHUB-3809")
  public void anInterruptOfTheWaitSkipsTheStoppedInvocations() throws InterruptedException {
    PooledHeldSample.arm();
    TestListenerAdapter tla = new TestListenerAdapter();
    TestNG testng = create(PooledHeldSample.class);
    testng.addListener((ITestNGListener) tla);
    Thread runner = Thread.currentThread();
    Thread interrupter =
        new Thread(
            () -> {
              try {
                Thread.sleep(200);
                runner.interrupt();
              } catch (InterruptedException ignored) {
                // The test ended first.
              }
            });

    interrupter.start();
    boolean interrupted;
    try {
      testng.run();
    } finally {
      // Read and clear the status first: join() throws on a thread that is interrupted.
      interrupted = Thread.interrupted();
      interrupter.join();
    }

    assertThat(interrupted).as("the interrupt status is kept").isTrue();
    assertThat(tla.getFailedTests()).isEmpty();
    assertThat(tla.getSkippedTests())
        .hasSize(4)
        .allSatisfy(
            result -> assertThat(result.getThrowable()).isInstanceOf(InterruptedException.class));
  }

  public static class ThrowingOneError implements ITestListener {
    static final AssertionError ERROR = new AssertionError("listener error");

    @Override
    public void onTestFailure(ITestResult result) {
      throw ERROR;
    }

    @Override
    public void onTestSkipped(ITestResult result) {
      throw ERROR;
    }
  }

  public static class ThrowingOnFailure implements ITestListener {
    @Override
    public void onTestFailure(ITestResult result) {
      throw new IllegalStateException("listener failure");
    }

    @Override
    public void onTestSkipped(ITestResult result) {
      throw new IllegalStateException("listener failure");
    }
  }

  public static class ContextCapture implements ITestListener, ISuiteListener {
    final List<ITestContext> contexts = new ArrayList<>();
    final List<ISuite> suites = new ArrayList<>();

    @Override
    public void onStart(ITestContext context) {
      contexts.add(context);
    }

    @Override
    public void onStart(ISuite suite) {
      suites.add(suite);
    }
  }
}
