package org.testng.test.osgi.embedded;

import static org.assertj.core.api.Assertions.assertThat;
import static org.testng.test.osgi.embedded.OsgiFramework.ASSERTJ;
import static org.testng.test.osgi.embedded.OsgiFramework.BYTE_BUDDY;
import static org.testng.test.osgi.embedded.OsgiFramework.IMPORT_PACKAGE_CONSUMER;
import static org.testng.test.osgi.embedded.OsgiFramework.JCOMMANDER;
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
 * A consumer can resolve after testng-asserts is installed, but before the TestNG bundle is
 * refreshed. It then sees two {@code org.testng.Assert} classes. The TestNG bundle still serves its
 * own copy in {@code org.testng}. {@code org.testng.asserts} comes from testng-asserts, which
 * exports it at a higher version, and its {@code SoftAssert} calls the {@code Assert} of
 * testng-asserts. No API type passes between the two packages, so the consumer still runs. A
 * refresh of the TestNG bundle leaves one {@code Assert}. This test pins both halves, so the
 * documented need for a refresh stays true. The methods run in order and share the framework.
 */
public class ConsumerResolvedBeforeRefreshTest {
  private static final String CONSUMER_CLASS = "testng.osgi.consumer.AssertionsConsumer";

  private OsgiFramework framework;
  private Bundle testng;
  private Bundle consumer;

  @BeforeClass
  public void installTheAssertionsBundleWithoutRefreshingTestng() throws Exception {
    framework = OsgiFramework.start();
    for (String property : new String[] {JCOMMANDER, BYTE_BUDDY, ASSERTJ}) {
      framework.installAndStart(property);
    }
    testng = framework.installAndStart(TESTNG);
    framework.installAndStart(TESTNG_ASSERTS);
    consumer = framework.installAndStart(IMPORT_PACKAGE_CONSUMER);
  }

  @AfterClass(alwaysRun = true)
  public void stopFramework() throws Exception {
    if (framework != null) {
      framework.close();
    }
  }

  @Test
  public void beforeTheRefreshTheConsumerSeesTwoAssertClasses() throws Exception {
    assertThat(providerOf(consumer, "org.testng")).isEqualTo("org.testng");
    assertThat(providerOf(consumer, "org.testng.asserts")).isEqualTo("org.testng.asserts");
    assertThat(bundleOf(assertSeen())).isEqualTo("org.testng");
    assertThat(bundleOf(assertOfSoftAssert())).isEqualTo("org.testng.asserts");
    assertThat(assertSeen()).isNotSameAs(assertOfSoftAssert());
    run(consumer, CONSUMER_CLASS);
  }

  @Test(dependsOnMethods = "beforeTheRefreshTheConsumerSeesTwoAssertClasses")
  public void afterTheRefreshTheConsumerSeesOneAssertClass() throws Exception {
    framework.refresh(testng);

    assertThat(bundleOf(assertSeen())).isEqualTo("org.testng.asserts");
    assertThat(assertSeen()).isSameAs(assertOfSoftAssert());
    run(consumer, CONSUMER_CLASS);
  }

  private Class<?> assertSeen() throws ClassNotFoundException {
    return consumer.loadClass("org.testng.Assert");
  }

  private Class<?> assertOfSoftAssert() throws ClassNotFoundException {
    return consumer
        .loadClass("org.testng.asserts.SoftAssert")
        .getClassLoader()
        .loadClass("org.testng.Assert");
  }

  private static String bundleOf(Class<?> type) {
    return FrameworkUtil.getBundle(type).getSymbolicName();
  }
}
