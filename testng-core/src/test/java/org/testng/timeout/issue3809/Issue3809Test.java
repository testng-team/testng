package org.testng.timeout.issue3809;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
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
import org.testng.timeout.samples.issue3809.PooledHeldSample;
import org.testng.timeout.samples.issue3809.PooledHugeTimeOutSample;
import org.testng.timeout.samples.issue3809.PooledRetriedHeldSample;
import org.testng.timeout.samples.issue3809.PooledShortSample;
import org.testng.timeout.samples.issue3809.PooledSleepSample;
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
   * its result.
   */
  @Test(description = "GITHUB-3809")
  public void aListenerThatThrowsLosesNoResult() {
    PooledHeldSample.arm();
    ContextCapture capture = new ContextCapture();
    TestNG testng = create(PooledHeldSample.class);
    testng.addListener((ITestNGListener) capture);
    testng.addListener((ITestNGListener) new ThrowingOnFailure());

    // In a run without parallel mode, the exception of a listener ends the run, as for any result.
    assertThatThrownBy(testng::run).hasMessage("listener failure");

    ITestContext context = capture.contexts.get(0);
    assertThat(context.getFailedTests().size()).isEqualTo(2);
    assertThat(context.getSkippedTests().size()).isEqualTo(2);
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
