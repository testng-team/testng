package org.testng.invocationcount;

import static org.assertj.core.api.Assertions.assertThat;
import static org.testng.invocationcount.samples.TimedInvocationsSample.NO_TIME_OUT;
import static org.testng.invocationcount.samples.TimedInvocationsSample.OWN_THREAD;
import static org.testng.invocationcount.samples.TimedInvocationsSample.SAME_THREAD;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.internal.invokers.InvokeMethodRunnable;
import org.testng.internal.thread.ThreadTimeoutException;
import org.testng.invocationcount.samples.ObservedInvocationCountSample;
import org.testng.invocationcount.samples.StoppedTimedInvocationsSample;
import org.testng.invocationcount.samples.TimedInvocationsSample;
import org.testng.xml.XmlSuite;
import test.SimpleBaseTest;

public class TimedInvocationCountTest extends SimpleBaseTest {

  @DataProvider
  public Object[][] samples() {
    return new Object[][] {
      {TimedInvocationsSample.WithoutTimeOut.class, false, 4, NO_TIME_OUT},
      {TimedInvocationsSample.WithTimeOut.class, false, 4, OWN_THREAD},
      {TimedInvocationsSample.WithTimeOut.class, true, 4, OWN_THREAD},
      {TimedInvocationsSample.WithInvocationTimeOut.class, false, 1, OWN_THREAD},
      {TimedInvocationsSample.WithInvocationTimeOut.class, true, 1, OWN_THREAD},
      {TimedInvocationsSample.WithTimeOutOnAThreadPool.class, false, 4, SAME_THREAD},
      {TimedInvocationsSample.WithInvocationTimeOutOnAThreadPool.class, false, 4, SAME_THREAD},
      {TimedInvocationsSample.WithInvocationTimeOutAndRows.class, false, 2, OWN_THREAD}
    };
  }

  /**
   * The body runs four times, and each run counts once, with or without a {@code timeOut} or an
   * {@code invocationTimeOut}, with or without a thread pool. A method with a time-out that is not
   * a pooled invocation runs on a thread of its own. Without a thread pool, the invocations of a
   * method with an {@code invocationTimeOut} run in one timed call for each row, and the call gives
   * one result.
   */
  @Test(dataProvider = "samples")
  public void eachInvocationRunsAndCountsOnce(
      Class<?> sample, boolean parallel, int results, String path) {
    TimedInvocationsSample.reset();
    TestNG testng = create(sample);
    if (parallel) {
      // The method then runs in a thread of TestNG, which waits for the time-out itself.
      testng.setParallel(XmlSuite.ParallelMode.METHODS);
      testng.setThreadCount(2);
    }
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    testng.run();

    assertThat(listener.getFailedTests()).isEmpty();
    assertThat(listener.getSkippedTests()).isEmpty();
    assertThat(TimedInvocationsSample.runsOf(sample)).isEqualTo(4);
    assertThat(TimedInvocationsSample.PATHS).containsExactly(path);
    assertThat(listener.getPassedTests())
        .hasSize(results)
        .allSatisfy(
            result -> assertThat(result.getMethod().getCurrentInvocationCount()).isEqualTo(4));
  }

  @DataProvider
  public Object[][] stoppedCalls() {
    return new Object[][] {
      {TimedInvocationsSample.WithTimeOut.class},
      {TimedInvocationsSample.WithInvocationTimeOut.class}
    };
  }

  /** A stopped call starts no invocation, whether it runs one invocation or all of them. */
  @Test(dataProvider = "stoppedCalls")
  public void aStoppedCallStartsNoInvocation(Class<?> sample) throws Exception {
    TimedInvocationsSample.reset();
    TestNG testng = create(sample);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    testng.run();
    ITestResult result = listener.getPassedTests().get(0);
    TimedInvocationsSample.reset();

    InvokeMethodRunnable call =
        new InvokeMethodRunnable(
            result.getMethod(),
            Objects.requireNonNull(result.getInstance()),
            new Object[0],
            null,
            result);
    call.stop();

    assertThat(call.call()).isTrue();
    assertThat(TimedInvocationsSample.runsOf(sample)).isZero();
  }

  /**
   * A failure stops the invocations of a method with an {@code invocationTimeOut}. The call still
   * counts as all the invocations, so the {@code lastTimeOnly} configuration method runs.
   */
  @Test
  public void aFailureStopsTheInvocationsAndTheyAllCount() {
    StoppedTimedInvocationsSample.reset();

    ITestResult result = runOne(StoppedTimedInvocationsSample.FailsOnTheSecondInvocation.class);

    assertThat(result.getStatus()).isEqualTo(ITestResult.FAILURE);
    assertThat(result.getThrowable()).isInstanceOf(IllegalStateException.class);
    assertThat(result.getMethod().getCurrentInvocationCount()).isEqualTo(3);
    assertThat(StoppedTimedInvocationsSample.CALLS)
        .containsExactly("beforeMethod", "f", "f", "afterMethod");
  }

  /**
   * A setup failure skips the timed call of a method with an {@code invocationTimeOut}. The skip
   * counts as all the invocations, as a result of the call does, so the {@code lastTimeOnly}
   * configuration method runs.
   */
  @Test
  public void aSetUpFailureSkipsTheInvocationsAndTheyAllCount() {
    StoppedTimedInvocationsSample.reset();
    TestNG testng = create(StoppedTimedInvocationsSample.SetUpFails.class);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    testng.run();

    assertThat(listener.getPassedTests()).isEmpty();
    assertThat(listener.getFailedTests()).isEmpty();
    assertThat(listener.getSkippedTests()).hasSize(1);
    ITestResult result = listener.getSkippedTests().get(0);
    assertThat(result.getMethod().getCurrentInvocationCount()).isEqualTo(3);
    assertThat(StoppedTimedInvocationsSample.CALLS).containsExactly("beforeMethod", "afterMethod");
  }

  @DataProvider
  public Object[][] retriedSamples() {
    return new Object[][] {
      {
        StoppedTimedInvocationsSample.RetriedTimedCall.class,
        List.of("beforeMethod", "f", "f", "f", "f", "f", "afterMethod")
      },
      {
        StoppedTimedInvocationsSample.RetriedLastInvocation.class,
        List.of("beforeMethod", "f", "f", "f", "afterMethod")
      }
    };
  }

  /**
   * The {@code lastTimeOnly} configuration method waits for the retry, and runs once, after it. The
   * {@code firstTimeOnly} one does not run again for the retry. A failed timed call of a method
   * with an {@code invocationTimeOut} counts as all its invocations, and so does its retry. A
   * failed last invocation without a time-out counts as the last one, and so does its retry.
   */
  @Test(dataProvider = "retriedSamples")
  public void theLastTimeOnlyConfigurationWaitsForTheRetry(Class<?> sample, List<String> calls) {
    StoppedTimedInvocationsSample.reset();
    TestNG testng = create(sample);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    testng.run();

    assertThat(listener.getFailedTests()).isEmpty();
    assertThat(listener.getSkippedTests())
        .singleElement()
        .satisfies(result -> assertThat(result.wasRetried()).isTrue());
    assertThat(listener.getPassedTests()).isNotEmpty();
    assertThat(StoppedTimedInvocationsSample.CALLS).containsExactlyElementsOf(calls);
  }

  /**
   * A retry that cannot build its row again invokes nothing. The {@code lastTimeOnly} configuration
   * method that waited for it then runs.
   */
  @Test
  public void theLastTimeOnlyConfigurationRunsWhenTheRetryInvokesNothing() {
    StoppedTimedInvocationsSample.reset();
    TestNG testng = create(StoppedTimedInvocationsSample.RetryWithoutARow.class);
    testng.run();

    assertThat(StoppedTimedInvocationsSample.CALLS)
        .containsExactly("beforeMethod", "f", "afterMethod");
  }

  /**
   * A retry that asks the data provider again and invokes nothing does not decide that the method
   * has no rows left: the second row of the original call runs, and the {@code lastTimeOnly}
   * configuration runs once, after it.
   */
  @Test
  public void theLastTimeOnlyConfigurationWaitsForTheRowsLeftAfterARetryThatInvokesNothing() {
    StoppedTimedInvocationsSample.reset();
    TestNG testng = create(StoppedTimedInvocationsSample.RetryWithARowThatDoesNotFit.class);
    testng.run();

    assertThat(StoppedTimedInvocationsSample.CALLS)
        .containsExactly("beforeMethod", "f1", "f2", "f2", "afterMethod");
  }

  /**
   * The retries of the invocations in a thread pool invoke nothing, and the pool runs the {@code
   * lastTimeOnly} configuration once, after all of its invocations.
   */
  @Test
  public void thePoolRunsTheLastTimeOnlyConfigurationOnceAfterRetriesThatInvokeNothing() {
    StoppedTimedInvocationsSample.reset();
    TestNG testng = create(StoppedTimedInvocationsSample.PooledRetryWithARowThatDoesNotFit.class);
    testng.run();

    List<String> calls = StoppedTimedInvocationsSample.CALLS;
    assertThat(calls).first().isEqualTo("beforeMethod");
    assertThat(calls).last().isEqualTo("afterMethod");
    assertThat(calls).filteredOn("afterMethod"::equals).hasSize(1);
    assertThat(calls).filteredOn("f"::equals).hasSize(3);
    assertThat(calls).filteredOn("rows for the retry"::equals).hasSize(3);
  }

  @DataProvider
  public Object[][] retriesWhoseRowsFail() {
    return new Object[][] {
      {
        StoppedTimedInvocationsSample.LastRetryFailsInHasNext.class,
        "hasNext of the retry",
        List.of("beforeMethod", "f1", "afterMethod")
      },
      {
        StoppedTimedInvocationsSample.LastRetryFailsInNext.class,
        "next of the retry",
        List.of("beforeMethod", "f1", "afterMethod")
      },
      {
        StoppedTimedInvocationsSample.RetryFailsInHasNextWithARowLeft.class,
        "hasNext of the retry",
        List.of("beforeMethod", "f1", "f2", "afterMethod")
      },
      {
        StoppedTimedInvocationsSample.RetryFailsInNextWithARowLeft.class,
        "next of the retry",
        List.of("beforeMethod", "f1", "f2", "afterMethod")
      }
    };
  }

  /**
   * A retry whose data provider fails while its rows are read invokes nothing, and its result
   * carries that failure. The {@code lastTimeOnly} configuration method that waited for it runs
   * once, after the rows of the first call that are left.
   */
  @Test(dataProvider = "retriesWhoseRowsFail")
  public void aRetryWhoseRowsFailIsReportedAndTheLastTimeOnlyConfigurationRuns(
      Class<?> sample, String failure, List<String> calls) {
    StoppedTimedInvocationsSample.reset();
    TestNG testng = create(sample);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    testng.run();

    assertThat(StoppedTimedInvocationsSample.CALLS).containsExactlyElementsOf(calls);
    assertThat(listener.getFailedTests()).isEmpty();
    assertThat(listener.getSkippedTests())
        .filteredOn(result -> !result.wasRetried())
        .singleElement()
        .satisfies(
            result ->
                assertThat(result.getThrowable())
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage(failure));
  }

  /**
   * The retries of two rows of a parallel data provider ask the data provider again at the same
   * time. Neither changes which rows the method has left, so the {@code lastTimeOnly} configuration
   * method runs as it does without a retry. The parallel runner reads all the rows before they run,
   * so it runs after the last attempt of each row.
   */
  @Test
  public void parallelRetriesLeaveTheRowsOfTheMethodAsTheyAre() {
    StoppedTimedInvocationsSample.reset();
    TestNG testng = create(StoppedTimedInvocationsSample.ParallelRetries.class);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    testng.run();

    List<String> calls = StoppedTimedInvocationsSample.CALLS;
    assertThat(calls).as("%s", calls).filteredOn(call -> call.startsWith("timed out")).isEmpty();
    assertThat(calls).as("%s", calls).filteredOn("f1"::equals).hasSize(2);
    assertThat(calls).as("%s", calls).filteredOn("f2"::equals).hasSize(2);
    assertThat(calls).as("%s", calls).filteredOn("afterMethod"::equals).hasSize(2);
    assertThat(calls).last().isEqualTo("afterMethod");
    assertThat(listener.getFailedTests()).isEmpty();
    assertThat(listener.getPassedTests()).hasSize(2);
  }

  /**
   * The time-out stops the invocations of a method with an {@code invocationTimeOut}, and the call
   * counts as all of them. The invocation that ignores the interrupt ends after the run, and it
   * does not change the count or start another invocation.
   */
  @Test
  public void theTimeOutStopsTheInvocationsAndALateEndChangesNothing() throws InterruptedException {
    StoppedTimedInvocationsSample.reset();
    try {
      ITestResult result = runOne(StoppedTimedInvocationsSample.TimedOut.class);

      assertThat(result.getStatus()).isEqualTo(ITestResult.FAILURE);
      assertThat(result.getThrowable()).isInstanceOf(ThreadTimeoutException.class);
      assertThat(result.getMethod().getCurrentInvocationCount()).isEqualTo(3);
      assertThat(StoppedTimedInvocationsSample.CALLS)
          .containsExactly("beforeMethod", "f", "f", "afterMethod");

      Thread worker =
          Objects.requireNonNull(StoppedTimedInvocationsSample.worker, "no second invocation");
      StoppedTimedInvocationsSample.release.countDown();
      // The thread ends after the call, so no invocation can start after the join.
      worker.join(TimeUnit.SECONDS.toMillis(10));
      assertThat(worker.isAlive()).isFalse();

      assertThat(result.getMethod().getCurrentInvocationCount()).isEqualTo(3);
      assertThat(StoppedTimedInvocationsSample.CALLS)
          .containsExactly("beforeMethod", "f", "f", "afterMethod");
    } finally {
      // Release the worker also when an assertion fails, so that it does not outlive the test.
      StoppedTimedInvocationsSample.release.countDown();
      @Nullable Thread worker = StoppedTimedInvocationsSample.worker;
      if (worker != null) {
        worker.join(TimeUnit.SECONDS.toMillis(10));
      }
    }
  }

  @DataProvider
  public Object[][] observedCounts() {
    List<String> oneInvocationACall =
        List.of("before 0", "after 0", "retry 0", "before 1", "after 1", "before 2", "after 2");
    return new Object[][] {
      {ObservedInvocationCountSample.WithoutTimeOut.class, oneInvocationACall, 3},
      {ObservedInvocationCountSample.WithTimeOut.class, oneInvocationACall, 3},
      {
        ObservedInvocationCountSample.WithInvocationTimeOut.class,
        List.of("before 0", "after 0", "retry 0", "before 2", "after 2"),
        4
      }
    };
  }

  /**
   * The listeners and the retry analyzer of a call see the invocations of the calls before it.
   * TestNG counts the call after them, with or without a time-out, as it always did without one. A
   * call of a method with an {@code invocationTimeOut} counts as all its invocations, and so does
   * its retry.
   */
  @Test(dataProvider = "observedCounts")
  public void theCallbacksOfACallSeeTheInvocationsOfTheCallsBeforeIt(
      Class<?> sample, List<String> seen, int count) {
    ObservedInvocationCountSample.reset();
    TestNG testng = create(sample);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    testng.run();

    assertThat(ObservedInvocationCountSample.SEEN).containsExactlyElementsOf(seen);
    assertThat(listener.getFailedTests()).isEmpty();
    assertThat(listener.getSkippedTests())
        .singleElement()
        .satisfies(result -> assertThat(result.wasRetried()).isTrue());
    assertThat(listener.getPassedTests())
        .allSatisfy(
            result -> assertThat(result.getMethod().getCurrentInvocationCount()).isEqualTo(count));
  }

  private static ITestResult runOne(Class<?> sample) {
    TestNG testng = create(sample);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    testng.run();

    assertThat(listener.getPassedTests()).isEmpty();
    assertThat(listener.getFailedTests()).hasSize(1);
    return listener.getFailedTests().get(0);
  }
}
