package org.testng.timeout.issue3789;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.testng.IConfigurationListener;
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
import org.testng.internal.Configuration;
import org.testng.internal.ExitCode;
import org.testng.internal.concurrent.ThreadUtil;
import org.testng.internal.thread.ThreadTimeoutException;
import org.testng.timeout.samples.issue3789.BlockedAfterMethodLauncher;
import org.testng.timeout.samples.issue3789.HeldBeforeClassSample;
import org.testng.timeout.samples.issue3789.HeldSample;
import org.testng.timeout.samples.issue3789.NoTestMethodSample;
import org.testng.timeout.samples.issue3789.SlowThenQuickSample;
import org.testng.timeout.samples.issue3789.ThrowingOnStartListener;
import org.testng.timeout.samples.issue3789.TwoMethodsSample;
import org.testng.xml.XmlSuite;
import test.SimpleBaseTest;

/**
 * Under {@code parallel="tests"}, TestNG must tell a {@code <test>} worker that failed from one
 * that the suite time-out stopped, and from a wait that someone interrupted.
 */
public class Issue3789Test extends SimpleBaseTest {

  @AfterMethod(alwaysRun = true)
  public void releaseHold() throws InterruptedException {
    HeldSample.release.countDown();
    if (HeldSample.entered.getCount() == 0) {
      assertThat(HeldSample.returned.await(10, TimeUnit.SECONDS))
          .as("the held method returned")
          .isTrue();
    }
  }

  @Test(description = "GITHUB-3789")
  public void aTestThatFailsToStartIsSkippedWithItsCauseWhenNoTimeOutIsSet() {
    Run run = runGoodAndBad(/* timeOut */ null);

    assertTheBadTestIsSkippedWithItsCause(run);
  }

  @Test(description = "GITHUB-3789")
  public void aTestThatFailsToStartIsSkippedWithItsCauseWhenTheTimeOutDoesNotRunOut() {
    long start = System.nanoTime();
    Run run = runGoodAndBad("60000");
    long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);

    assertTheBadTestIsSkippedWithItsCause(run);
    assertThat(elapsedMillis).as("the run does not wait for the time-out").isLessThan(30_000L);
  }

  @Test(description = "GITHUB-3789")
  public void anInterruptedWaitSkipsTheUnfinishedMethodsWithoutATimeOut() throws Exception {
    HeldSample.arm();
    XmlSuite suite = createXmlSuite("issue3789-interrupted");
    suite.setParallel(XmlSuite.ParallelMode.TESTS);
    suite.setThreadCount(2);
    suite.setTimeOut("60000");
    createXmlTest(suite, "held", HeldSample.class);
    createXmlTest(suite, "good", TwoMethodsSample.class);

    TestNG testng = create(suite);
    TestListenerAdapter tla = new TestListenerAdapter();
    testng.addListener((ITestNGListener) tla);
    CountDownLatch goodFinished = new CountDownLatch(1);
    testng.addListener(
        (ITestNGListener)
            new ITestListener() {
              @Override
              public void onFinish(ITestContext context) {
                if ("good".equals(context.getName())) {
                  goodFinished.countDown();
                }
              }

              @Override
              public void onTestSkipped(ITestResult result) {
                // A listener that clears the interrupt status must not hide it from the caller.
                Thread.interrupted();
              }
            });
    AtomicBoolean interruptedAfterRun = new AtomicBoolean();
    Thread runner =
        new Thread(
            () -> {
              testng.run();
              interruptedAfterRun.set(Thread.currentThread().isInterrupted());
            },
            "issue3789-interrupted");
    runner.start();
    assertThat(HeldSample.entered.await(10, TimeUnit.SECONDS)).isTrue();
    // Interrupt only once the other <test> has ended, so that only the held method is unfinished.
    assertThat(goodFinished.await(10, TimeUnit.SECONDS)).isTrue();
    runner.interrupt();
    runner.join(10_000);
    assertThat(runner.isAlive()).as("the run ends without the held method").isFalse();

    assertThat(interruptedAfterRun.get()).as("the run keeps the interrupt status").isTrue();
    assertThat(tla.getPassedTests())
        .extracting(ITestResult::getName)
        .containsExactlyInAnyOrder("one", "two");
    assertThat(tla.getSkippedTests()).extracting(ITestResult::getName).containsExactly("held");
    assertThat(tla.getSkippedTests().get(0).getThrowable())
        .isInstanceOf(InterruptedException.class);
    assertThat(allResults(tla))
        .extracting(ITestResult::getThrowable)
        .noneMatch(ThreadTimeoutException.class::isInstance);
    assertThat(ExitCode.hasFailure(testng.getStatus())).isTrue();

    // The held method ends now. Its late result must not change what the run reported.
    HeldSample.release.countDown();
    assertThat(HeldSample.awaitWorkerEnd(10_000))
        .as("TestNG ended its work for the held method")
        .isTrue();
    assertThat(tla.getSkippedTests()).extracting(ITestResult::getName).containsExactly("held");
    assertThat(tla.getPassedTests()).extracting(ITestResult::getName).doesNotContain("held");
  }

  private static void assertTheBadTestIsSkippedWithItsCause(Run run) {
    assertThat(run.tla.getPassedTests())
        .extracting(r -> r.getTestContext().getName() + "." + r.getName())
        .containsExactlyInAnyOrder("good.one", "good.two");
    assertThat(run.tla.getFailedTests()).isEmpty();
    assertThat(run.tla.getSkippedTests())
        .extracting(r -> r.getTestContext().getName() + "." + r.getName())
        .containsExactlyInAnyOrder("bad.one", "bad.two");
    assertThat(run.tla.getSkippedTests())
        .extracting(ITestResult::getThrowable)
        .allSatisfy(t -> assertThat(t).isSameAs(run.listener.failure));
    assertThat(allResults(run.tla))
        .extracting(ITestResult::getThrowable)
        .noneMatch(ThreadTimeoutException.class::isInstance);
    assertThat(run.suite.getResults()).containsOnlyKeys("good", ThrowingOnStartListener.BAD);
    assertThat(ExitCode.hasFailure(run.testng.getStatus()))
        .as("a <test> that could not run fails the run")
        .isTrue();
  }

  private static List<ITestResult> allResults(TestListenerAdapter tla) {
    List<ITestResult> all = new ArrayList<>(tla.getPassedTests());
    all.addAll(tla.getFailedTests());
    all.addAll(tla.getSkippedTests());
    return all;
  }

  @Test(description = "GITHUB-3789")
  public void aListenerThatChangesTheStatusOfASkipMovesTheResult() {
    Run run = runGoodAndBad(/* timeOut */ null, new FailingTheSkipsListener());

    ITestContext bad = run.suite.getResults().get(ThrowingOnStartListener.BAD).getTestContext();
    assertThat(bad.getSkippedTests().getAllResults()).isEmpty();
    assertThat(bad.getFailedTests().getAllResults())
        .extracting(ITestResult::getName)
        .containsExactlyInAnyOrder("one", "two");
  }

  @Test(description = "GITHUB-3789")
  public void aListenerThatThrowsOnASkipDoesNotStopTheOtherResults() {
    ThrowingOnSkipListener throwing = new ThrowingOnSkipListener();

    assertThatThrownBy(() -> runGoodAndBad(/* timeOut */ null, throwing))
        .satisfies(
            e -> {
              assertThat(throwing.thrown).hasSize(2);
              assertThat(e).isSameAs(throwing.thrown.get(0));
              assertThat(e.getSuppressed()).containsExactly(throwing.thrown.get(1));
            });

    assertThat(throwing.skipped).containsExactlyInAnyOrder("one", "two");
    assertThat(throwing.suite.getResults()).containsKey(ThrowingOnStartListener.BAD);
    assertThat(
            throwing
                .suite
                .getResults()
                .get(ThrowingOnStartListener.BAD)
                .getTestContext()
                .getSkippedTests()
                .getAllResults())
        .extracting(ITestResult::getName)
        .containsExactlyInAnyOrder("one", "two");
  }

  @Test(description = "GITHUB-3789")
  public void aSubmissionThatFailsCancelsTheTasksAlreadyAccepted() throws Exception {
    CountDownLatch firstStarted = new CountDownLatch(1);
    CountDownLatch firstInterrupted = new CountDownLatch(1);
    CountDownLatch never = new CountDownLatch(1);
    Configuration configuration = new Configuration();
    // One thread and no queue: the second submission is rejected while the first task runs. The
    // executor waits until the first task runs, so that the cancellation has to interrupt it.
    configuration.setExecutorServiceFactory(
        (core, max, keepAlive, unit, queue, threadFactory) ->
            new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, new SynchronousQueue<>()) {
              private int submitted;

              @Override
              public void execute(Runnable command) {
                if (submitted++ > 0) {
                  try {
                    assertThat(firstStarted.await(5, TimeUnit.SECONDS)).isTrue();
                  } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                  }
                }
                super.execute(command);
              }
            });
    Runnable first =
        () -> {
          firstStarted.countDown();
          try {
            never.await(10, TimeUnit.SECONDS);
          } catch (InterruptedException e) {
            firstInterrupted.countDown();
          }
        };
    Runnable second =
        () -> {
          // Submitted after the first task holds the only thread.
        };
    List<Runnable> tasks = List.of(first, second);

    assertThatThrownBy(
            () ->
                ThreadUtil.executeAndWaitForOutcome(
                    configuration, "issue3789-rejected", tasks, 1, /* timeout */ 0))
        .isInstanceOf(RejectedExecutionException.class);
    assertThat(firstInterrupted.await(5, TimeUnit.SECONDS))
        .as("the accepted task is cancelled")
        .isTrue();
    never.countDown();
  }

  @Test(description = "GITHUB-3789")
  public void aTimeOutAfterTheLastTestMethodStillFailsTheRun() {
    XmlSuite suite = createXmlSuite("issue3789-blocked-finish");
    suite.setParallel(XmlSuite.ParallelMode.TESTS);
    suite.setThreadCount(2);
    suite.setTimeOut("1000");
    createXmlTest(suite, BlockingOnFinishListener.BLOCKED, TwoMethodsSample.class);
    createXmlTest(suite, "good", TwoMethodsSample.class);
    TestNG testng = create(suite);
    TestListenerAdapter tla = new TestListenerAdapter();
    BlockingOnFinishListener blocking = new BlockingOnFinishListener();
    testng.addListener((ITestNGListener) tla);
    testng.addListener((ITestNGListener) blocking);
    try {
      testng.run();
    } finally {
      blocking.release.countDown();
    }

    assertThat(blocking.entered.getCount()).as("onFinish was held").isZero();
    assertThat(tla.getFailedTests()).isEmpty();
    assertThat(tla.getSkippedTests()).isEmpty();
    assertThat(tla.getPassedTests()).hasSize(4);
    assertThat(ExitCode.hasFailure(testng.getStatus()))
        .as("a <test> that the time-out stopped in onFinish fails the run")
        .isTrue();
  }

  @Test(description = "GITHUB-3789")
  public void aFailedTestWithNoResultExitsAsFailedNotAsHasNoTest() {
    XmlSuite suite = createXmlSuite("issue3789-no-result");
    suite.setParallel(XmlSuite.ParallelMode.TESTS);
    suite.setThreadCount(2);
    createXmlTest(suite, ThrowingOnStartListener.BAD, NoTestMethodSample.class);
    createXmlTest(suite, "empty", NoTestMethodSample.class);
    TestNG testng = create(suite);
    testng.addListener((ITestNGListener) new ThrowingOnStartListener());

    testng.run();

    assertThat(testng.getStatus()).isEqualTo(ExitCode.FAILED);
  }

  /**
   * A {@code @BeforeClass} that the suite time-out stops gets the result of a {@code @BeforeClass}
   * that throws: a configuration failure, and its tests are skipped. A build tool that reads only
   * the results then still sees a failure.
   */
  @Test(description = "GITHUB-3789")
  public void aConfigurationMethodThatTheTimeOutStopsFailsAsIfItThrew() throws Exception {
    HeldBeforeClassSample.arm();
    XmlSuite suite = createXmlSuite("issue3789-held-before-class");
    suite.setParallel(XmlSuite.ParallelMode.TESTS);
    suite.setThreadCount(2);
    suite.setTimeOut("1000");
    createXmlTest(suite, "held", HeldBeforeClassSample.class);
    createXmlTest(suite, "good", TwoMethodsSample.class);
    TestNG testng = create(suite);
    TestListenerAdapter tla = new TestListenerAdapter();
    ConfigurationSuccesses successes = new ConfigurationSuccesses();
    testng.addListener((ITestNGListener) tla);
    testng.addListener((ITestNGListener) successes);
    try {
      testng.run();
    } finally {
      assertThat(HeldBeforeClassSample.releaseAndAwaitWorkerEnd(10_000))
          .as("the held @BeforeClass returned")
          .isTrue();
    }

    assertThat(tla.getConfigurationFailures())
        .singleElement()
        .satisfies(
            result -> {
              assertThat(result.getName()).isEqualTo("setUp");
              assertThat(result.getThrowable()).isInstanceOf(ThreadTimeoutException.class);
            });
    // The @BeforeClass returned after the time-out. Its own result is dropped.
    assertThat(successes.names).isEmpty();
    assertThat(tla.getSkippedTests())
        .extracting(ITestResult::getName)
        .containsExactlyInAnyOrder("a", "b");
    assertThat(tla.getFailedTests()).isEmpty();
    assertThat(tla.getPassedTests()).hasSize(2);
    assertThat(testng.getStatus()).isEqualTo(ExitCode.FAILED | ExitCode.SKIPPED);
  }

  /**
   * The time-out interrupts {@code slow()}, and the worker goes on with {@code quick()} and the
   * {@code @AfterTest}. TestNG waits a short time for the cancelled worker, so both keep their own
   * results.
   */
  @Test(description = "GITHUB-3789")
  public void aWorkerThatEndsSoonAfterTheTimeOutKeepsItsResults() {
    XmlSuite suite = createXmlSuite("issue3789-slow-then-quick");
    suite.setParallel(XmlSuite.ParallelMode.TESTS);
    suite.setThreadCount(2);
    suite.setTimeOut("1000");
    createXmlTest(suite, "slow", SlowThenQuickSample.class);
    createXmlTest(suite, "good", TwoMethodsSample.class);
    TestNG testng = create(suite);
    TestListenerAdapter tla = new TestListenerAdapter();
    ConfigurationSuccesses successes = new ConfigurationSuccesses();
    testng.addListener((ITestNGListener) tla);
    testng.addListener((ITestNGListener) successes);

    testng.run();

    assertThat(tla.getFailedTests())
        .singleElement()
        .satisfies(
            result -> {
              assertThat(result.getName()).isEqualTo("slow");
              assertThat(result.getThrowable()).isInstanceOf(InterruptedException.class);
            });
    assertThat(tla.getPassedTests()).extracting(ITestResult::getName).contains("quick");
    assertThat(tla.getSkippedTests()).isEmpty();
    assertThat(successes.names).containsExactly("tearDown");
    assertThat(testng.getStatus()).isEqualTo(ExitCode.FAILED);
  }

  /**
   * Every test method passes, so no result tells why the run fails. The log must. It goes through
   * slf4j-simple, which keeps the {@code System.out} it saw first, so the run happens in a child
   * Java virtual machine (JVM).
   */
  @Test(description = "GITHUB-3789")
  public void aTimeOutWithNoFailedMethodIsLogged() throws Exception {
    File outputDirectory = createDirInTempDir("issue3789-log");
    File log = new File(outputDirectory, "forked-output.log");
    List<String> command = new ArrayList<>();
    command.add(System.getProperty("java.home") + File.separator + "bin" + File.separator + "java");
    command.add("-cp");
    command.add(System.getProperty("java.class.path"));
    command.add(BlockedAfterMethodLauncher.class.getName());
    command.add(outputDirectory.getAbsolutePath());

    Process process =
        new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log).start();
    if (!process.waitFor(2, TimeUnit.MINUTES)) {
      process.destroyForcibly().waitFor();
      throw new AssertionError("The forked run did not finish within 2 minutes");
    }
    String output = new String(Files.readAllBytes(log.toPath()), StandardCharsets.UTF_8);

    assertThat(process.exitValue()).as("the exit code%n%s", output).isEqualTo(ExitCode.FAILED);
    assertThat(output)
        .contains(
            "The <test> "
                + BlockedAfterMethodLauncher.TEST_NAME
                + " did not end within the suite time-out of "
                + BlockedAfterMethodLauncher.TIME_OUT_MILLIS
                + " ms. The run fails.");
  }

  @Test(description = "GITHUB-3789")
  public void anInterruptAfterEveryWorkerEndedStillFailsTheRun() throws Exception {
    XmlSuite suite = createXmlSuite("issue3789-late-interrupt");
    suite.setParallel(XmlSuite.ParallelMode.TESTS);
    suite.setThreadCount(2);
    createXmlTest(suite, "first", TwoMethodsSample.class);
    createXmlTest(suite, "second", TwoMethodsSample.class);
    TestNG testng = create(suite);
    TestListenerAdapter tla = new TestListenerAdapter();
    testng.addListener((ITestNGListener) tla);
    // The interrupt comes when each worker has already ended normally: the race at its worst.
    // Only the first pool, the one of the <test> tags, is interrupted.
    AtomicBoolean interrupted = new AtomicBoolean();
    testng.setExecutorServiceFactory(
        (core, max, keepAlive, unit, queue, threadFactory) ->
            new ThreadPoolExecutor(core, max, keepAlive, unit, queue, threadFactory) {
              @Override
              public <T> List<Future<T>> invokeAll(
                  Collection<? extends Callable<T>> tasks, long timeout, TimeUnit timeUnit)
                  throws InterruptedException {
                List<Future<T>> futures = super.invokeAll(tasks, timeout, timeUnit);
                if (interrupted.compareAndSet(false, true)) {
                  throw new InterruptedException("interrupted after the last worker");
                }
                return futures;
              }
            });
    AtomicBoolean interruptedAfterRun = new AtomicBoolean();
    Thread runner =
        new Thread(
            () -> {
              testng.run();
              interruptedAfterRun.set(Thread.currentThread().isInterrupted());
            },
            "issue3789-late-interrupt");
    runner.start();
    runner.join(10_000);
    assertThat(runner.isAlive()).isFalse();

    assertThat(tla.getPassedTests()).hasSize(4);
    assertThat(interruptedAfterRun.get()).as("the run keeps the interrupt status").isTrue();
    assertThat(ExitCode.hasFailure(testng.getStatus()))
        .as("an interrupted run fails, even when every worker ended normally")
        .isTrue();
  }

  private Run runGoodAndBad(String timeOut, ITestNGListener... extraListeners) {
    XmlSuite suite = createXmlSuite("issue3789");
    suite.setParallel(XmlSuite.ParallelMode.TESTS);
    suite.setThreadCount(2);
    if (timeOut != null) {
      suite.setTimeOut(timeOut);
    }
    createXmlTest(suite, "good", TwoMethodsSample.class);
    createXmlTest(suite, ThrowingOnStartListener.BAD, TwoMethodsSample.class);

    TestNG testng = create(suite);
    TestListenerAdapter tla = new TestListenerAdapter();
    ThrowingOnStartListener listener = new ThrowingOnStartListener();
    SuiteHolder holder = new SuiteHolder();
    testng.addListener((ITestNGListener) tla);
    testng.addListener((ITestNGListener) listener);
    testng.addListener((ITestNGListener) holder);
    for (ITestNGListener extra : extraListeners) {
      testng.addListener(extra);
    }
    testng.run();
    return new Run(testng, tla, listener, holder.suite);
  }

  private static final class Run {
    private final TestNG testng;
    private final TestListenerAdapter tla;
    private final ThrowingOnStartListener listener;
    private final ISuite suite;

    private Run(
        TestNG testng, TestListenerAdapter tla, ThrowingOnStartListener listener, ISuite suite) {
      this.testng = testng;
      this.tla = tla;
      this.listener = listener;
      this.suite = suite;
    }
  }

  private static final class ConfigurationSuccesses implements IConfigurationListener {
    final List<String> names = new CopyOnWriteArrayList<>();

    @Override
    public void onConfigurationSuccess(ITestResult itr) {
      names.add(itr.getName());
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
   * Holds {@code onFinish} of the {@code <test>} named {@value #BLOCKED} until the test releases
   * it, and ignores interruption. A hold ends after 10 seconds at the latest.
   */
  private static final class BlockingOnFinishListener implements ITestListener {
    private static final String BLOCKED = "blocked";
    private final CountDownLatch entered = new CountDownLatch(1);
    private final CountDownLatch release = new CountDownLatch(1);

    @Override
    public void onFinish(ITestContext context) {
      if (!BLOCKED.equals(context.getName())) {
        return;
      }
      entered.countDown();
      long end = System.currentTimeMillis() + 10_000;
      while (release.getCount() > 0 && System.currentTimeMillis() < end) {
        try {
          release.await(50, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
          // Keep onFinish held across the cancellation, as a stubborn listener does.
        }
      }
    }
  }

  /** Changes each skip to a failure, as a listener may do. */
  private static final class FailingTheSkipsListener implements ITestListener {
    @Override
    public void onTestSkipped(ITestResult result) {
      result.setStatus(ITestResult.FAILURE);
    }
  }

  /** Throws a new exception on each skip, and records the name of each skipped method. */
  private static final class ThrowingOnSkipListener implements ITestListener {
    private final List<RuntimeException> thrown = new CopyOnWriteArrayList<>();
    private final List<String> skipped = new CopyOnWriteArrayList<>();
    private volatile ISuite suite;

    @Override
    public void onTestSkipped(ITestResult result) {
      suite = result.getTestContext().getSuite();
      skipped.add(result.getName());
      RuntimeException failure = new IllegalStateException("onTestSkipped fails");
      thrown.add(failure);
      throw failure;
    }
  }
}
