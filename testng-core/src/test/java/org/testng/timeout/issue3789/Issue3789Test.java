package org.testng.timeout.issue3789;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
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
import org.testng.internal.thread.ThreadTimeoutException;
import org.testng.timeout.samples.issue3789.HeldSample;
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
    assertThat(HeldSample.returned.await(10, TimeUnit.SECONDS)).isTrue();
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

  private Run runGoodAndBad(String timeOut) {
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

  private static final class SuiteHolder implements ISuiteListener {
    private ISuite suite;

    @Override
    public void onFinish(ISuite suite) {
      this.suite = suite;
    }
  }
}
