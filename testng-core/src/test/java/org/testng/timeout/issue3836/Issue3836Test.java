package org.testng.timeout.issue3836;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.testng.ITestNGListener;
import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.internal.ExitCode;
import org.testng.internal.thread.ThreadTimeoutException;
import org.testng.timeout.samples.issue3836.SleepySample;
import org.testng.timeout.samples.issue3836.StubbornTimedSample;
import org.testng.xml.XmlSuite;
import test.SimpleBaseTest;

public class Issue3836Test extends SimpleBaseTest {

  private static final long DRAIN_MILLIS = 10_000L;

  @DataProvider(name = "threadPools")
  public Object[][] threadPools() {
    return new Object[][] {{false}, {true}};
  }

  @Test(dataProvider = "threadPools", description = "GITHUB-3836")
  public void zeroTimeOutMeansNoTimeOutUnderParallelMethods(boolean useGlobalThreadPool) {
    XmlSuite suite = createXmlSuite("issue3836");
    suite.setParallel(XmlSuite.ParallelMode.METHODS);
    suite.setThreadCount(1);
    suite.setTimeOut("0");
    createXmlTest(suite, "t", SleepySample.class);

    TestNG testng = create(suite);
    testng.shouldUseGlobalThreadPool(useGlobalThreadPool);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener((ITestNGListener) listener);
    testng.run();

    assertThat(testng.getStatus()).isZero();
    assertThat(listener.getPassedTests()).hasSize(3);
    assertThat(listener.getFailedTests()).isEmpty();
  }

  @Test(dataProvider = "threadPools", description = "GITHUB-3836")
  public void aTimedMethodThatIgnoresInterruptionEndsAtItsTimeOut(boolean useGlobalThreadPool)
      throws InterruptedException {
    StubbornTimedSample.reset();
    long startNanos = System.nanoTime();
    try {
      XmlSuite suite = createXmlSuite("issue3836-stubborn");
      suite.setParallel(XmlSuite.ParallelMode.METHODS);
      suite.setThreadCount(1);
      suite.setTimeOut("0");
      createXmlTest(suite, "t", StubbornTimedSample.class);

      TestNG testng = create(suite);
      testng.shouldUseGlobalThreadPool(useGlobalThreadPool);
      TestListenerAdapter listener = new TestListenerAdapter();
      testng.addListener((ITestNGListener) listener);
      testng.run();

      long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
      assertThat(elapsedMillis)
          .as("the run must end at the time-out of the method")
          .isLessThan(TimeUnit.SECONDS.toMillis(10));
      assertThat(testng.getStatus()).isEqualTo(ExitCode.FAILED);
      assertThat(listener.getPassedTests()).isEmpty();
      assertThat(listener.getFailedTests())
          .singleElement()
          .extracting(ITestResult::getThrowable)
          .isInstanceOf(ThreadTimeoutException.class);
    } finally {
      StubbornTimedSample.release();
      @Nullable Thread worker = StubbornTimedSample.worker();
      if (worker != null) {
        worker.join(DRAIN_MILLIS);
        assertThat(worker.isAlive())
            .as("the method's thread still runs after its release")
            .isFalse();
      }
    }
  }
}
