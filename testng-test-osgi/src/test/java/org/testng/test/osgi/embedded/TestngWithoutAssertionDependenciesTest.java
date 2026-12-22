package org.testng.test.osgi.embedded;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.testng.test.osgi.embedded.OsgiFramework.IMPORT_PACKAGE_CONSUMER;
import static org.testng.test.osgi.embedded.OsgiFramework.JCOMMANDER;
import static org.testng.test.osgi.embedded.OsgiFramework.REQUIRE_BUNDLE_CONSUMER;
import static org.testng.test.osgi.embedded.OsgiFramework.TESTNG;
import static org.testng.test.osgi.embedded.OsgiFramework.run;

import java.util.Arrays;
import org.osgi.framework.Bundle;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/**
 * The TestNG bundle requires {@code org.testng.asserts} and imports AssertJ optionally. A runtime
 * that uses no TestNG assertion therefore provisions TestNG and JCommander only. It needs no
 * testng-asserts, AssertJ or Byte Buddy. Its consumers resolve and run their tests. An assertion,
 * which delegates to AssertJ, is the first thing to fail there.
 */
public class TestngWithoutAssertionDependenciesTest {
  private OsgiFramework framework;
  private Bundle testng;
  private Bundle requireBundleConsumer;
  private Bundle importPackageConsumer;

  @BeforeClass
  public void startFrameworkWithTestngAndJcommanderOnly() throws Exception {
    framework = OsgiFramework.start();
    framework.installAndStart(JCOMMANDER);
    testng = framework.installAndStart(TESTNG);
    requireBundleConsumer = framework.installAndStart(REQUIRE_BUNDLE_CONSUMER);
    importPackageConsumer = framework.installAndStart(IMPORT_PACKAGE_CONSUMER);
  }

  @AfterClass(alwaysRun = true)
  public void stopFramework() throws Exception {
    if (framework != null) {
      framework.close();
    }
  }

  @Test
  public void noAssertionDependencyIsInstalled() {
    assertThat(Arrays.stream(framework.bundles()).map(Bundle::getSymbolicName))
        .doesNotContain("org.testng.asserts", "assertj-core", "net.bytebuddy.byte-buddy");
    assertThat(testng.getState()).isEqualTo(Bundle.ACTIVE);
  }

  @Test
  public void consumersRunTestsThatUseNoAssertion() throws Exception {
    for (Bundle consumer : new Bundle[] {requireBundleConsumer, importPackageConsumer}) {
      assertThat(consumer.getState()).isEqualTo(Bundle.ACTIVE);
      run(consumer, "testng.osgi.consumer.NoAssertionsConsumer");
    }
  }

  /** The reporters come from a module of their own, which the TestNG bundle includes (#3025). */
  @Test
  public void consumersGetTheDefaultReports() throws Exception {
    for (Bundle consumer : new Bundle[] {requireBundleConsumer, importPackageConsumer}) {
      run(consumer, "testng.osgi.consumer.ReportsConsumer");
    }
  }

  @Test
  public void anAssertionNeedsAssertJ() {
    assertThatThrownBy(
            () -> run(requireBundleConsumer, "testng.osgi.consumer.AssertionsOnlyConsumer"))
        .isInstanceOf(NoClassDefFoundError.class)
        .hasMessageContaining("org/assertj");
  }
}
