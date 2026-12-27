package org.testng.test.osgi.embedded;

import static org.assertj.core.api.Assertions.assertThat;
import static org.testng.test.osgi.embedded.OsgiFramework.CLI_RUNNER;
import static org.testng.test.osgi.embedded.OsgiFramework.TESTNG;
import static org.testng.test.osgi.embedded.OsgiFramework.TESTNG_CLI;

import java.util.List;
import java.util.ServiceLoader;
import org.osgi.framework.Bundle;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/**
 * GITHUB-4066. The testng-cli jar is a fragment of the TestNG bundle, without a runner. Another
 * project brings the runner in a fragment of its own. TestNG starts without them, and finds the
 * runner once both are attached.
 */
public class CommandLineFragmentTest {
  private OsgiFramework framework;
  private Bundle testng;

  @BeforeClass
  public void startFrameworkWithTestngOnly() throws Exception {
    framework = OsgiFramework.start();
    testng = framework.installAndStart(TESTNG);
  }

  @AfterClass(alwaysRun = true)
  public void stopFramework() throws Exception {
    if (framework != null) {
      framework.close();
    }
  }

  @Test
  public void testngHasNoRunnerOfItsOwn() throws Exception {
    assertThat(runners()).isEmpty();
  }

  @Test(dependsOnMethods = "testngHasNoRunnerOfItsOwn")
  public void theCommandLineFragmentHasNoRunner() throws Exception {
    framework.install(TESTNG_CLI);
    framework.refresh(testng);

    assertThat(testng.getState()).isEqualTo(Bundle.ACTIVE);
    assertThat(testng.loadClass("org.testng.cli.AbstractCliRunner")).isNotNull();
    assertThat(runners()).isEmpty();
  }

  @Test(dependsOnMethods = "theCommandLineFragmentHasNoRunner")
  public void testngFindsTheRunnerOfAnotherFragment() throws Exception {
    framework.install(CLI_RUNNER);
    framework.refresh(testng);

    assertThat(testng.getState()).isEqualTo(Bundle.ACTIVE);
    assertThat(runners())
        .singleElement()
        .satisfies(
            runner -> {
              assertThat(runner.getClass().getName()).isEqualTo("testng.osgi.cli.Runner");
              assertThat(statusOf(runner, "testng.osgi.cli.SampleTest")).isEqualTo(0);
            });
  }

  /** Runs a test class. The types of the bundle are not those of this test. */
  private static Object statusOf(Object runner, String testClass) throws Exception {
    Class<?> listener = runner.getClass().getClassLoader().loadClass("org.testng.ITestListener");
    Object run =
        runner
            .getClass()
            .getMethod("run", String[].class, listener)
            .invoke(runner, new String[] {testClass}, null);
    return run.getClass().getMethod("getStatus").invoke(run);
  }

  /** The runners that TestNG finds: it searches the class loader of its own bundle first. */
  private List<Object> runners() throws ClassNotFoundException {
    Class<?> spi = testng.loadClass("org.testng.ITestNGCliRunner");
    return ServiceLoader.load(spi, spi.getClassLoader()).stream()
        .<Object>map(ServiceLoader.Provider::get)
        .toList();
  }
}
