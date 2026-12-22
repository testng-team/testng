package org.testng.test.osgi.embedded;

import static org.assertj.core.api.Assertions.assertThat;
import static org.testng.test.osgi.embedded.OsgiFramework.JCOMMANDER;
import static org.testng.test.osgi.embedded.OsgiFramework.TESTNG;
import static org.testng.test.osgi.embedded.OsgiFramework.TESTNG_CLI;

import java.util.List;
import java.util.ServiceLoader;
import org.osgi.framework.Bundle;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/**
 * GITHUB-2736. The command line is in the testng-cli jar, a fragment of the TestNG bundle. TestNG
 * starts without it, and finds its runner once the fragment is attached.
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
  public void testngFindsTheRunnerOfTheFragment() throws Exception {
    framework.installAndStart(JCOMMANDER);
    framework.install(TESTNG_CLI);
    framework.refresh(testng);

    assertThat(testng.getState()).isEqualTo(Bundle.ACTIVE);
    assertThat(runners()).containsExactly("org.testng.cli.jcommander.JCommanderCliRunner");
  }

  /** The runners that TestNG finds: it searches the class loader of its own bundle first. */
  private List<String> runners() throws ClassNotFoundException {
    Class<?> spi = testng.loadClass("org.testng.ITestNGCliRunner");
    return ServiceLoader.load(spi, spi.getClassLoader()).stream()
        .map(provider -> provider.get().getClass().getName())
        .toList();
  }
}
