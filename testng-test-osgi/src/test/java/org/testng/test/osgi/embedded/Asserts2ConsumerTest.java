package org.testng.test.osgi.embedded;

import static org.assertj.core.api.Assertions.assertThat;
import static org.testng.test.osgi.embedded.OsgiFramework.ASSERTJ;
import static org.testng.test.osgi.embedded.OsgiFramework.ASSERTS2_IMPORT_PACKAGE_CONSUMER;
import static org.testng.test.osgi.embedded.OsgiFramework.ASSERTS2_REQUIRE_BUNDLE_CONSUMER;
import static org.testng.test.osgi.embedded.OsgiFramework.BYTE_BUDDY;
import static org.testng.test.osgi.embedded.OsgiFramework.OPENTEST4J;
import static org.testng.test.osgi.embedded.OsgiFramework.TESTNG;
import static org.testng.test.osgi.embedded.OsgiFramework.TESTNG_ASSERTS2;
import static org.testng.test.osgi.embedded.OsgiFramework.run;

import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/**
 * GITHUB-3456. testng-asserts 2 has {@code Assert} in {@code org.testng.asserts}. A bundle that
 * uses it runs with this TestNG bundle, and one that only requires {@code org.testng} still gets
 * the assertions from it.
 */
public class Asserts2ConsumerTest {
  private static final String CONSUMER_CLASS = "testng.osgi.consumer.asserts2.Asserts2Consumer";

  private OsgiFramework framework;
  private Bundle importPackageConsumer;
  private Bundle requireBundleConsumer;

  @BeforeClass
  public void startFramework() throws Exception {
    framework = OsgiFramework.start();
    for (String property :
        new String[] {BYTE_BUDDY, ASSERTJ, OPENTEST4J, TESTNG_ASSERTS2, TESTNG}) {
      framework.install(property);
    }
    importPackageConsumer = framework.install(ASSERTS2_IMPORT_PACKAGE_CONSUMER);
    requireBundleConsumer = framework.install(ASSERTS2_REQUIRE_BUNDLE_CONSUMER);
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
    run(importPackageConsumer, CONSUMER_CLASS);
  }

  @Test
  public void requireBundleConsumerRunsItsTests() throws Exception {
    run(requireBundleConsumer, CONSUMER_CLASS);
  }

  @Test
  public void bothConsumersSeeTheSameAssert() throws Exception {
    Class<?> fromImports = importPackageConsumer.loadClass("org.testng.asserts.Assert");
    assertThat(requireBundleConsumer.loadClass("org.testng.asserts.Assert")).isSameAs(fromImports);
    assertThat(FrameworkUtil.getBundle(fromImports).getVersion().getMajor()).isEqualTo(2);
  }
}
