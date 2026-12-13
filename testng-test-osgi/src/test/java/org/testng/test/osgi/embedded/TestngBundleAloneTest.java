package org.testng.test.osgi.embedded;

import static org.assertj.core.api.Assertions.assertThat;
import static org.testng.test.osgi.embedded.OsgiFramework.ASSERTJ;
import static org.testng.test.osgi.embedded.OsgiFramework.BYTE_BUDDY;
import static org.testng.test.osgi.embedded.OsgiFramework.IMPORT_PACKAGE_CONSUMER;
import static org.testng.test.osgi.embedded.OsgiFramework.JCOMMANDER;
import static org.testng.test.osgi.embedded.OsgiFramework.REQUIRE_BUNDLE_CONSUMER;
import static org.testng.test.osgi.embedded.OsgiFramework.TESTNG;
import static org.testng.test.osgi.embedded.OsgiFramework.TESTNG_ASSERTS;
import static org.testng.test.osgi.embedded.OsgiFramework.providerOf;
import static org.testng.test.osgi.embedded.OsgiFramework.run;

import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/**
 * The TestNG bundle holds the assertions itself (#3771). A runtime with no testng-asserts bundle,
 * but with AssertJ and Byte Buddy, therefore runs its consumers. The requirement on {@code
 * org.testng.asserts} is optional, and the framework wires it only when the bundle resolves. An
 * assertions bundle installed afterwards is used once the TestNG bundle is refreshed. The consumers
 * keep working across the switch. The methods run in order and share the framework.
 */
public class TestngBundleAloneTest {
  private static final String CONSUMER_CLASS = "testng.osgi.consumer.AssertionsConsumer";

  private OsgiFramework framework;
  private Bundle testng;
  private Bundle requireBundleConsumer;
  private Bundle importPackageConsumer;

  @BeforeClass
  public void startFrameworkWithoutTheAssertionsBundle() throws Exception {
    framework = OsgiFramework.start();
    // AssertJ is what org.testng.Assert delegates to; it is not the assertions bundle.
    for (String property : new String[] {JCOMMANDER, BYTE_BUDDY, ASSERTJ}) {
      framework.installAndStart(property);
    }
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
  public void testngServesTheAssertionsOnItsOwn() throws Exception {
    assertThat(testng.getState()).isEqualTo(Bundle.ACTIVE);
    assertThat(providerOf(importPackageConsumer, "org.testng.asserts")).isEqualTo("org.testng");
    assertThat(bundleOf(requireBundleConsumer.loadClass("org.testng.Assert")))
        .isEqualTo("org.testng");
    run(requireBundleConsumer, CONSUMER_CLASS);
    run(importPackageConsumer, CONSUMER_CLASS);
  }

  @Test(dependsOnMethods = "testngServesTheAssertionsOnItsOwn")
  public void anAssertionsBundleInstalledLaterIsUsedAfterARefresh() throws Exception {
    framework.installAndStart(TESTNG_ASSERTS);

    // TestNG was resolved before the assertions bundle existed, so it still serves its own copy.
    assertThat(bundleOf(requireBundleConsumer.loadClass("org.testng.Assert")))
        .isEqualTo("org.testng");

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
