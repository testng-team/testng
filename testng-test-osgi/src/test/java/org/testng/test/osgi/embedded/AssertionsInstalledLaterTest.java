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

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleException;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/**
 * The TestNG bundle requires org.testng.asserts optionally (#3643), so TestNG starts without
 * testng-asserts and AssertJ. An optional requirement is only wired when the bundle resolves:
 * assertions installed afterwards stay out of sight until the TestNG bundle is refreshed. This pins
 * both halves of that contract. The methods run in order and share the framework.
 */
public class AssertionsInstalledLaterTest {
  private static final String CONSUMER_CLASS = "testng.osgi.consumer.AssertionsConsumer";

  private OsgiFramework framework;
  private Bundle testng;
  private Bundle requireBundleConsumer;
  private Bundle importPackageConsumer;

  @BeforeClass
  public void startFrameworkWithoutAssertions() throws Exception {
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
  public void testngStartsWithoutAssertions() throws Exception {
    assertThat(testng.getState()).isEqualTo(Bundle.ACTIVE);
    assertThat(requireBundleConsumer.loadClass("org.testng.TestNG")).isNotNull();
    assertThatThrownBy(() -> requireBundleConsumer.loadClass("org.testng.Assert"))
        .isInstanceOf(ClassNotFoundException.class);
    // It imports org.testng.asserts, which nothing exports yet.
    assertThatThrownBy(importPackageConsumer::start).isInstanceOf(BundleException.class);
  }

  @Test(dependsOnMethods = "testngStartsWithoutAssertions")
  public void assertionsInstalledLaterNeedARefreshOfTestng() throws Exception {
    framework.installAndStart(BYTE_BUDDY);
    framework.installAndStart(ASSERTJ);
    framework.installAndStart(TESTNG_ASSERTS);

    // TestNG was resolved before the assertions existed, so it still lacks them.
    assertThatThrownBy(() -> requireBundleConsumer.loadClass("org.testng.Assert"))
        .isInstanceOf(ClassNotFoundException.class);

    framework.refresh(testng);

    assertThat(testng.getState()).isEqualTo(Bundle.ACTIVE);
    run(requireBundleConsumer, CONSUMER_CLASS);
    importPackageConsumer.start();
    run(importPackageConsumer, CONSUMER_CLASS);
  }
}
