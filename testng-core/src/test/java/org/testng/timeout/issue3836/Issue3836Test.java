package org.testng.timeout.issue3836;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import org.testng.IClassListener;
import org.testng.ITestClass;
import org.testng.ITestNGListener;
import org.testng.ITestResult;
import org.testng.SkipException;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.timeout.samples.issue3836.InterruptibleSample;
import org.testng.timeout.samples.issue3836.SkippingConfigurationSample;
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
   * interruption and hold until the test releases them. With {@code time-out="0"}, the results are
   * the ones of a run with no {@code time-out} attribute, and the invocations never run on more
   * threads than the {@code threadPoolSize}.
   *
   * <p>With a {@code timeOut}, the run ends at that time-out while the invocations are still held,
   * and the threads of the graph end with it. With an {@code invocationTimeOut} only, TestNG waits
   * for the invocations, with or without the {@code time-out} attribute, so the test releases them
   * after a moment.
   */
  @Test(dataProvider = "pooledSamples", description = "GITHUB-3836")
  public void aPooledMethodThatIgnoresInterruptionKeepsItsThreadPoolSize(
      Class<?> sample, boolean endsAtTheTimeOut, boolean useGlobalThreadPool, boolean onTheTest)
      throws InterruptedException {
    List<String> outcomes = new ArrayList<>();
    // An empty time-out stands for no time-out attribute.
    for (String timeOut : List.of("0", "")) {
      StubbornTimedSample.reset();
      Thread releaser = endsAtTheTimeOut ? null : releaseAfter(500);
      try {
        long startNanos = System.nanoTime();
        Run run = run(sample, timeOut, useGlobalThreadPool, onTheTest);
        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

        assertThat(StubbornTimedSample.mostRunningAtOnce())
            .as("the invocations must not run on more threads than the threadPoolSize")
            .isBetween(1, 2);
        if (endsAtTheTimeOut) {
          assertThat(elapsedMillis)
              .as("the run must end at the time-out of the method, not when the method ends")
              .isLessThan(DRAIN_MILLIS);
          assertThat(StubbornTimedSample.threads())
              .as("the invocations are still held when the run ends")
              .isNotEmpty()
              .allMatch(Thread::isAlive);
        }
        assertThat(run.graphThreads).as("the threads that ran the graph workers").isNotEmpty();
        Set<Thread> graphThreads = new HashSet<>(run.graphThreads);
        graphThreads.addAll(graphThreads(run.testName));
        for (Thread graphThread : graphThreads) {
          graphThread.join(DRAIN_MILLIS);
          assertThat(graphThread.isAlive())
              .as("the thread %s of the graph must end with the run", graphThread.getName())
              .isFalse();
        }
        outcomes.add(outcome(run));
        assertThat(
                run.listener.getPassedTests().size()
                    + run.listener.getFailedTests().size()
                    + run.listener.getSkippedTests().size())
            .as("an invocation has at most one result")
            .isLessThanOrEqualTo(4);
      } finally {
        if (releaser != null) {
          releaser.join(DRAIN_MILLIS);
        }
        releaseAndDrain();
      }
    }

    assertThat(outcomes.get(0))
        .as("time-out=\"0\" and no time-out attribute")
        .isEqualTo(outcomes.get(1));
    if (sample == StubbornTimedSample.PooledWithInvocationTimeOut.class) {
      // Each invocation has one result: two end within the invocationTimeOut, two do not.
      assertThat(outcomes.get(0))
          .isEqualTo(
              "status=1 passed=[stubborn, stubborn]"
                  + " failed=[stubborn:ThreadTimeoutException, stubborn:ThreadTimeoutException]"
                  + " skipped=[]");
    } else {
      // No invocation ends within its timeOut, so none passes. TestNG does not report these
      // invocations yet: that is GITHUB-3809, not this issue.
      assertThat(outcomes.get(0)).doesNotContain("passed=[stubborn");
    }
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

  /**
   * Under {@code parallel="tests"}, the suite time-out interrupts the thread of a {@code <test>}
   * that waits for its graph. With {@code time-out="0"} on the {@code <test>}, that wait has no
   * time-out of its own. TestNG then cancels the work of the graph: the method that runs is
   * interrupted, and the method that has not started never runs. {@code GraphOrchestratorTest}
   * checks that the cancellation leaves a shared pool running.
   */
  @Test(dataProvider = "globalThreadPool", description = "GITHUB-3836", timeOut = 30_000)
  public void anInterruptedTestCancelsTheWorkOfItsGraph(boolean useGlobalThreadPool)
      throws InterruptedException {
    InterruptibleSample.reset();
    XmlSuite suite = createXmlSuite("issue3836-interrupted");
    suite.setParallel(XmlSuite.ParallelMode.TESTS);
    suite.setTimeOut("300");
    XmlTest test =
        createXmlTest(suite, "issue3836-" + RUNS.incrementAndGet(), InterruptibleSample.class);
    test.setParallel(XmlSuite.ParallelMode.METHODS);
    test.setThreadCount(1);
    test.setTimeOut(0);
    TestNG testng = create(suite);
    testng.shouldUseGlobalThreadPool(useGlobalThreadPool);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener((ITestNGListener) listener);

    long startNanos = System.nanoTime();
    testng.run();
    long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

    assertThat(InterruptibleSample.awaitInterruption(DRAIN_MILLIS))
        .withFailMessage("the method that runs must be interrupted when its <test> stops")
        .isTrue();
    assertThat(elapsedMillis).isLessThan(DRAIN_MILLIS);
    assertThat(InterruptibleSample.secondRan())
        .withFailMessage("a method of a cancelled graph must not start")
        .isFalse();
  }

  @DataProvider(name = "pooledSamples")
  public Object[][] pooledSamples() {
    List<Object[]> rows = new ArrayList<>();
    for (Object[] pools : threadPools()) {
      rows.add(new Object[] {StubbornTimedSample.Pooled.class, true, pools[0], pools[1]});
      rows.add(
          new Object[] {
            StubbornTimedSample.PooledWithInvocationTimeOut.class, false, pools[0], pools[1]
          });
    }
    return rows.toArray(new Object[0][]);
  }

  /**
   * A configuration method with a time-out that throws a {@code SkipException} is skipped, not
   * failed, under {@code parallel="methods"} and {@code time-out="0"}.
   */
  @Test(dataProvider = "skippingConfigurations", description = "GITHUB-3836")
  public void aTimedConfigurationThatSkipsIsSkipped(Class<?> sample, boolean useGlobalThreadPool) {
    Run run = run(sample, "0", useGlobalThreadPool, false);

    assertThat(run.listener.getConfigurationFailures()).isEmpty();
    assertThat(run.listener.getConfigurationSkips())
        .singleElement()
        .satisfies(r -> assertThat(r.getThrowable()).isInstanceOf(SkipException.class));
  }

  @DataProvider(name = "skippingConfigurations")
  public Object[][] skippingConfigurations() {
    return new Object[][] {
      {SkippingConfigurationSample.SkippingBefore.class, false},
      {SkippingConfigurationSample.SkippingBefore.class, true},
      {SkippingConfigurationSample.SkippingAfter.class, false},
      {SkippingConfigurationSample.SkippingAfter.class, true},
    };
  }

  @DataProvider(name = "globalThreadPool")
  public Object[][] globalThreadPool() {
    return new Object[][] {{false}, {true}};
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
    GraphThreadRecorder recorder = new GraphThreadRecorder();
    testng.addListener(recorder);
    testng.run();
    return new Run(testName, testng, listener, recorder.threads());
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
                // Start the delay once a method runs, so that a slow start of the nested run does
                // not release the method before its time-out.
                if (StubbornTimedSample.awaitEntry(DRAIN_MILLIS)) {
                  Thread.sleep(millis);
                }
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
    private final List<Thread> graphThreads;

    private Run(
        String testName, TestNG testng, TestListenerAdapter listener, List<Thread> graphThreads) {
      this.testName = testName;
      this.testng = testng;
      this.listener = listener;
      this.graphThreads = graphThreads;
    }
  }

  /**
   * Records the thread of each graph worker. A worker calls {@link IClassListener#onBeforeClass} on
   * its own thread, with a dedicated pool and with the shared pool, whatever the thread name is.
   */
  public static final class GraphThreadRecorder implements IClassListener {
    private final Set<Thread> threads = ConcurrentHashMap.newKeySet();

    @Override
    public void onBeforeClass(ITestClass testClass) {
      threads.add(Thread.currentThread());
    }

    List<Thread> threads() {
      return List.copyOf(threads);
    }
  }
}
