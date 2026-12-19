package org.testng.timeout.issue3836;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import org.testng.ITestNGListener;
import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.timeout.samples.issue3836.SleepySample;
import org.testng.timeout.samples.issue3836.StubbornTimedSample;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;
import test.SimpleBaseTest;

/**
 * Under {@code parallel="methods"}, an explicit {@code time-out="0"} means no time-out. TestNG then
 * waits for the methods as it does for a {@code <test>} with no time-out. See GITHUB-3836.
 */
public class Issue3836Test extends SimpleBaseTest {

  private static final long DRAIN_MILLIS = 10_000L;
  private static final AtomicInteger RUNS = new AtomicInteger();

  @DataProvider(name = "threadPools")
  public Object[][] threadPools() {
    return new Object[][] {
      {false, false}, {true, false}, {false, true}, {true, true},
    };
  }

  @Test(dataProvider = "threadPools", description = "GITHUB-3836")
  public void zeroTimeOutMeansNoTimeOutUnderParallelMethods(
      boolean useGlobalThreadPool, boolean onTheTest) {
    Run run = run(SleepySample.class, "0", useGlobalThreadPool, onTheTest);

    assertThat(run.testng.getStatus()).isZero();
    assertThat(run.listener.getPassedTests()).hasSize(3);
    assertThat(run.listener.getFailedTests()).isEmpty();
    assertThat(run.listener.getSkippedTests()).isEmpty();
  }

  /**
   * A method with a {@code threadPoolSize} runs its invocations on a pool of their own. They ignore
   * interruption and never end before the test releases them. With {@code time-out="0"}, the run
   * still ends at the time-out of the method, the threads of the graph end with it, and the results
   * are the ones of a run with no {@code time-out} attribute.
   */
  @Test(dataProvider = "threadPools", description = "GITHUB-3836")
  public void aPooledMethodThatIgnoresInterruptionDoesNotKeepTheRunOpen(
      boolean useGlobalThreadPool, boolean onTheTest) throws InterruptedException {
    List<String> outcomes = new ArrayList<>();
    // An empty time-out stands for no time-out attribute.
    for (String timeOut : List.of("0", "")) {
      StubbornTimedSample.reset();
      try {
        long startNanos = System.nanoTime();
        Run run = run(StubbornTimedSample.Pooled.class, timeOut, useGlobalThreadPool, onTheTest);
        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

        assertThat(elapsedMillis)
            .as("the run must end at the time-out of the method, not when the method ends")
            .isLessThan(DRAIN_MILLIS);
        assertThat(StubbornTimedSample.threads())
            .as("the invocations are still held when the run ends")
            .isNotEmpty()
            .allMatch(Thread::isAlive);
        for (Thread graphThread : graphThreads(run.testName)) {
          graphThread.join(DRAIN_MILLIS);
          assertThat(graphThread.isAlive())
              .as("the thread %s of the graph must end with the run", graphThread.getName())
              .isFalse();
        }
        outcomes.add(outcome(run));
      } finally {
        releaseAndDrain();
      }
    }

    assertThat(outcomes.get(0))
        .as("time-out=\"0\" and no time-out attribute")
        .isEqualTo(outcomes.get(1));
  }

  /**
   * A method with a time-out runs on the graph worker. It ignores interruption until the test
   * releases it. With {@code time-out="0"}, TestNG waits for it and reports its time-out, exactly
   * as without the {@code time-out} attribute.
   */
  @Test(dataProvider = "threadPools", description = "GITHUB-3836")
  public void aTimedMethodThatIgnoresInterruptionIsReportedAsWithNoTimeOutAttribute(
      boolean useGlobalThreadPool, boolean onTheTest) throws InterruptedException {
    List<String> outcomes = new ArrayList<>();
    // An empty time-out stands for no time-out attribute.
    for (String timeOut : List.of("0", "")) {
      StubbornTimedSample.reset();
      Thread releaser = releaseAfter(500);
      try {
        Run run = run(StubbornTimedSample.Single.class, timeOut, useGlobalThreadPool, onTheTest);
        outcomes.add(outcome(run));
      } finally {
        releaser.join(DRAIN_MILLIS);
        releaseAndDrain();
      }
    }

    assertThat(outcomes.get(0))
        .as("time-out=\"0\" and no time-out attribute")
        .isEqualTo(outcomes.get(1))
        .isEqualTo("status=1 passed=[] failed=[stubborn:ThreadTimeoutException] skipped=[]");
  }

  private static Run run(
      Class<?> testClass, String timeOut, boolean useGlobalThreadPool, boolean onTheTest) {
    String testName = "issue3836-" + RUNS.incrementAndGet();
    XmlSuite suite = createXmlSuite("issue3836");
    suite.setParallel(XmlSuite.ParallelMode.METHODS);
    suite.setThreadCount(1);
    XmlTest test = createXmlTest(suite, testName, testClass);
    if (!timeOut.isEmpty()) {
      if (onTheTest) {
        test.setTimeOut(Long.parseLong(timeOut));
      } else {
        suite.setTimeOut(timeOut);
      }
    }

    TestNG testng = create(suite);
    testng.shouldUseGlobalThreadPool(useGlobalThreadPool);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener((ITestNGListener) listener);
    testng.run();
    return new Run(testName, testng, listener);
  }

  private static String outcome(Run run) {
    return "status="
        + run.testng.getStatus()
        + " passed="
        + describe(run.listener.getPassedTests())
        + " failed="
        + describe(run.listener.getFailedTests())
        + " skipped="
        + describe(run.listener.getSkippedTests());
  }

  private static List<String> describe(List<ITestResult> results) {
    List<String> names = new ArrayList<>();
    for (ITestResult result : results) {
      Throwable throwable = result.getThrowable();
      names.add(
          result.getName() + (throwable == null ? "" : ":" + throwable.getClass().getSimpleName()));
    }
    names.sort(null);
    return names;
  }

  private static List<Thread> graphThreads(String testName) {
    String prefix = "TestNG-test-" + testName + "-";
    return Thread.getAllStackTraces().keySet().stream()
        .filter(thread -> thread.getName().startsWith(prefix))
        .collect(Collectors.toList());
  }

  private static Thread releaseAfter(long millis) {
    Thread releaser =
        new Thread(
            () -> {
              try {
                Thread.sleep(millis);
              } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
              }
              StubbornTimedSample.release();
            },
            "issue3836-releaser");
    releaser.start();
    return releaser;
  }

  private static void releaseAndDrain() throws InterruptedException {
    StubbornTimedSample.release();
    for (Thread thread : StubbornTimedSample.threads()) {
      thread.join(DRAIN_MILLIS);
      assertThat(thread.isAlive())
          .as("the thread %s still runs after its release", thread.getName())
          .isFalse();
    }
  }

  private static final class Run {
    private final String testName;
    private final TestNG testng;
    private final TestListenerAdapter listener;

    private Run(String testName, TestNG testng, TestListenerAdapter listener) {
      this.testName = testName;
      this.testng = testng;
      this.listener = listener;
    }
  }
}
