package org.testng.test.osgi.embedded;

import static org.assertj.core.api.Assertions.assertThat;
import static org.testng.test.osgi.embedded.OsgiFramework.ASSERTJ;
import static org.testng.test.osgi.embedded.OsgiFramework.BYTE_BUDDY;
import static org.testng.test.osgi.embedded.OsgiFramework.IMPORT_PACKAGE_CONSUMER;
import static org.testng.test.osgi.embedded.OsgiFramework.JCOMMANDER;
import static org.testng.test.osgi.embedded.OsgiFramework.REQUIRE_BUNDLE_CONSUMER;
import static org.testng.test.osgi.embedded.OsgiFramework.STANDALONE_CONSUMER;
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
 * A bundle written against TestNG 7.12.0 keeps working with this build, imports and manifest
 * unchanged (#3643).
 *
 * <p>The consumers are bundles of their own, compiled against the {@code apiBaselineVersion} jar,
 * with the manifests that a consumer of 7.12.0 has: one imports the packages, the other requires
 * the bundle. Each one hands a test class it ships to TestNG and checks the outcome through a
 * listener, so annotation discovery, the run and the assertions all go through the consumer's own
 * wiring.
 */
public class MigratedConsumerTest {
  private static final String CONSUMER_CLASS = "testng.osgi.consumer.AssertionsConsumer";

  private OsgiFramework framework;
  private Bundle importPackageConsumer;
  private Bundle requireBundleConsumer;
  private Bundle standaloneConsumer;

  @BeforeClass
  public void startFramework() throws Exception {
    framework = OsgiFramework.start();
    for (String property : new String[] {JCOMMANDER, BYTE_BUDDY, ASSERTJ, TESTNG_ASSERTS, TESTNG}) {
      framework.install(property);
    }
    importPackageConsumer = framework.install(IMPORT_PACKAGE_CONSUMER);
    requireBundleConsumer = framework.install(REQUIRE_BUNDLE_CONSUMER);
    standaloneConsumer = framework.install(STANDALONE_CONSUMER);
    for (Bundle bundle : framework.bundles()) {
      bundle.start();
    }
  }

  @AfterClass(alwaysRun = true)
  public void stopFramework() throws Exception {
    if (framework != null) {
      framework.close();
    }
  }

  @Test
  public void importPackageConsumerRunsItsTests() throws Exception {
    assertThat(providerOf(importPackageConsumer, "org.testng")).isEqualTo("org.testng");
    run(importPackageConsumer, CONSUMER_CLASS);
  }

  @Test
  public void requireBundleConsumerRunsItsTests() throws Exception {
    run(requireBundleConsumer, CONSUMER_CLASS);
  }

  /**
   * A consumer asking for the assertion half of {@code org.testng} through the mandatory attribute
   * is wired to org.testng.asserts directly, even with the TestNG bundle installed.
   */
  @Test
  public void standaloneConsumerIsWiredToTheAssertionsBundle() throws Exception {
    assertThat(providerOf(standaloneConsumer, "org.testng")).isEqualTo("org.testng.asserts");
    assertThat(providerOf(standaloneConsumer, "org.testng.asserts"))
        .isEqualTo("org.testng.asserts");
    run(standaloneConsumer, "testng.osgi.consumer.AssertionsOnlyConsumer");
  }

  /** Every way in sees one org.testng.Assert, so assertion classes never clash across bundles. */
  @Test
  public void everyConsumerSeesTheSameAssertionClasses() throws Exception {
    for (String className : new String[] {"org.testng.Assert", "org.testng.asserts.SoftAssert"}) {
      Class<?> fromImports = importPackageConsumer.loadClass(className);
      assertThat(requireBundleConsumer.loadClass(className)).isSameAs(fromImports);
      assertThat(standaloneConsumer.loadClass(className)).isSameAs(fromImports);
      assertThat(FrameworkUtil.getBundle(fromImports).getSymbolicName())
          .isEqualTo("org.testng.asserts");
    }
  }
}
