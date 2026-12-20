package org.testng.timeout.issue3809;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.TimeUnit;
import org.testng.ITestNGListener;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;
import org.testng.internal.ExitCode;
import org.testng.internal.thread.ThreadTimeoutException;
import org.testng.timeout.samples.issue3809.PooledHeldSample;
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
}
