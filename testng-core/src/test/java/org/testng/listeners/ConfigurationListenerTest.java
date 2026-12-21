package org.testng.listeners;

import static org.assertj.core.api.Assertions.assertThat;

import org.testng.IConfigurationListener;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.ITestResult;
import org.testng.SkipException;
import org.testng.TestNG;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.testng.listeners.samples.ConfigurationListenerFailSampleTest;
import org.testng.listeners.samples.ConfigurationListenerSkipSampleTest;
import org.testng.listeners.samples.ConfigurationListenerSucceedSampleTest;
import test.SimpleBaseTest;

public class ConfigurationListenerTest extends SimpleBaseTest {

  public static class Issue3166Sample {

    @BeforeClass
    public void firstBeforeClass() {
      throw new SkipException("Skip");
    }

    @BeforeClass(dependsOnMethods = "firstBeforeClass")
    public void secondBeforeClass() {}

    @Test
    public void test() {}
  }

  public static class CL implements IConfigurationListener {

    private static int m_status = 0;
    private Throwable throwable;

    @Override
    public void beforeConfiguration(ITestResult tr) {
      m_status += 1;
    }

    @Override
    public void onConfigurationSuccess(ITestResult itr) {
      m_status += 3;
    }

    @Override
    public void onConfigurationFailure(ITestResult itr) {
      m_status += 5;
    }

    @Override
    public void onConfigurationSkip(ITestResult itr) {
      m_status += 7;
      if (itr.getMethod().getMethodName().equals("secondBeforeClass")) {
        throwable = itr.getThrowable();
      }
    }
  }

  private void runTest(Class<?> cls, int expected) {
    TestNG tng = create(cls);
    CL listener = new CL();
    CL.m_status = 0;
    tng.addListener(listener);
    tng.run();

    assertThat(CL.m_status).isEqualTo(expected);
  }

  @Test
  public void shouldSucceed() {
    runTest(ConfigurationListenerSucceedSampleTest.class, 1 + 3);
  }

  @Test
  public void shouldFail() {
    runTest(ConfigurationListenerFailSampleTest.class, 1 + 5);
  }

  @Test
  public void shouldSkip() {
    runTest(ConfigurationListenerSkipSampleTest.class, 1 + 1 + 5 + 7); // fail + skip
  }

  @Test(description = "GITHUB-3166")
  public void skippedConfigurationShouldHaveThrowable() {
    TestNG tng = create(Issue3166Sample.class);
    CL listener = new CL();
    tng.addListener(listener);
    tng.run();

    assertThat(listener.throwable).isNotNull();
    assertThat(listener.throwable instanceof SkipException).isTrue();
    assertThat(listener.throwable.getMessage()).isEqualTo("Skip");
  }

  public static class Issue3920Sample {

    static boolean setUpRan;
    static boolean testRan;

    @BeforeMethod
    public void setUp() {
      setUpRan = true;
    }

    @Test
    public void test() {
      testRan = true;
    }
  }

  public static class SkipFromInvokedMethodListener
      implements IInvokedMethodListener, IConfigurationListener {

    int configurationSkips;
    int configurationFailures;
    boolean skipWithCause;

    @Override
    public void beforeInvocation(IInvokedMethod method, ITestResult result) {
      if (method.isConfigurationMethod()) {
        if (skipWithCause) {
          throw new SkipException("skipped by the listener", new IllegalStateException());
        }
        throw new SkipException("skipped by the listener");
      }
    }

    @Override
    public void onConfigurationSkip(ITestResult tr) {
      configurationSkips++;
    }

    @Override
    public void onConfigurationFailure(ITestResult tr) {
      configurationFailures++;
    }
  }

  @Test(description = "GITHUB-3920")
  public void listenerSkipShouldNotifyConfigurationSkipOnce() {
    Issue3920Sample.setUpRan = false;
    Issue3920Sample.testRan = false;
    TestNG tng = create(Issue3920Sample.class);
    SkipFromInvokedMethodListener listener = new SkipFromInvokedMethodListener();
    tng.addListener(listener);
    tng.run();

    assertThat(listener.configurationSkips).isEqualTo(1);
    assertThat(listener.configurationFailures).isZero();
    assertThat(Issue3920Sample.setUpRan).isFalse();
    assertThat(Issue3920Sample.testRan).isFalse();
  }

  @Test(description = "GITHUB-3920")
  public void listenerSkipWithCauseShouldNotifyConfigurationSkipOnce() {
    Issue3920Sample.setUpRan = false;
    Issue3920Sample.testRan = false;
    TestNG tng = create(Issue3920Sample.class);
    SkipFromInvokedMethodListener listener = new SkipFromInvokedMethodListener();
    listener.skipWithCause = true;
    tng.addListener(listener);
    tng.run();

    assertThat(listener.configurationSkips).isEqualTo(1);
    assertThat(listener.configurationFailures).isZero();
    assertThat(Issue3920Sample.setUpRan).isFalse();
    assertThat(Issue3920Sample.testRan).isFalse();
  }
}
