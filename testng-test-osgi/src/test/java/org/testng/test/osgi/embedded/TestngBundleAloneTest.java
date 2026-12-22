package org.testng.test.osgi.embedded;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.testng.test.osgi.embedded.OsgiFramework.ASSERTJ;
import static org.testng.test.osgi.embedded.OsgiFramework.BYTE_BUDDY;
import static org.testng.test.osgi.embedded.OsgiFramework.IMPORT_PACKAGE_CONSUMER;
import static org.testng.test.osgi.embedded.OsgiFramework.JCOMMANDER;
import static org.testng.test.osgi.embedded.OsgiFramework.REQUIRE_BUNDLE_CONSUMER;
import static org.testng.test.osgi.embedded.OsgiFramework.TESTNG;
import static org.testng.test.osgi.embedded.OsgiFramework.TESTNG_ASSERTS;
import static org.testng.test.osgi.embedded.OsgiFramework.run;

import java.util.Arrays;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleException;
import org.osgi.framework.FrameworkUtil;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/**
 * GITHUB-3197. The TestNG bundle has no assertion classes. It runs tests on its own, and a consumer
 * that uses the assertions needs the org.testng.asserts bundle.
 */
public class TestngBundleAloneTest {
  private static final String CONSUMER_CLASS = "testng.osgi.consumer.AssertionsConsumer";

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
    importPackageConsumer = framework.install(IMPORT_PACKAGE_CONSUMER);
  }

  @AfterClass(alwaysRun = true)
  public void stopFramework() throws Exception {
    if (framework != null) {
      framework.close();
    }
  }

  @Test
  public void testngRunsTestsThatUseNoAssertion() throws Exception {
    assertThat(Arrays.stream(framework.bundles()).map(Bundle::getSymbolicName))
        .doesNotContain("org.testng.asserts", "assertj-core", "net.bytebuddy.byte-buddy");
    assertThat(testng.getState()).isEqualTo(Bundle.ACTIVE);
    run(requireBundleConsumer, "testng.osgi.consumer.NoAssertionsConsumer");
  }

  @Test
  public void theAssertionsAreMissingWithoutTheirBundle() {
    assertThatThrownBy(() -> requireBundleConsumer.loadClass("org.testng.Assert"))
        .isInstanceOf(ClassNotFoundException.class);
    assertThatThrownBy(() -> importPackageConsumer.start())
        .isInstanceOf(BundleException.class)
        .hasMessageContaining("org.testng.asserts");
  }

  /** The framework wires an optional requirement when it resolves the bundle, not later. */
  @Test(
      dependsOnMethods = {
        "testngRunsTestsThatUseNoAssertion",
        "theAssertionsAreMissingWithoutTheirBundle"
      })
  public void anAssertionsBundleInstalledLaterIsUsedAfterARefresh() throws Exception {
    for (String property : new String[] {BYTE_BUDDY, ASSERTJ, TESTNG_ASSERTS}) {
      framework.installAndStart(property);
    }
    importPackageConsumer.start();
    for (Bundle consumer : new Bundle[] {requireBundleConsumer, importPackageConsumer}) {
      assertThatThrownBy(() -> consumer.loadClass("org.testng.Assert"))
          .isInstanceOf(ClassNotFoundException.class);
    }

    framework.refresh(testng);

    assertThat(testng.getState()).isEqualTo(Bundle.ACTIVE);
    for (Bundle consumer : new Bundle[] {requireBundleConsumer, importPackageConsumer}) {
      assertThat(bundleOf(consumer.loadClass("org.testng.Assert"))).isEqualTo("org.testng.asserts");
      run(consumer, CONSUMER_CLASS);
    }
  }

  private static String bundleOf(Class<?> type) {
    return FrameworkUtil.getBundle(type).getSymbolicName();
  }
}
