package org.testng.test.osgi.embedded;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.testng.test.osgi.embedded.OsgiFramework.ASSERTJ;
import static org.testng.test.osgi.embedded.OsgiFramework.BYTE_BUDDY;
import static org.testng.test.osgi.embedded.OsgiFramework.STANDALONE_CONSUMER;
import static org.testng.test.osgi.embedded.OsgiFramework.TESTNG_ASSERTS;
import static org.testng.test.osgi.embedded.OsgiFramework.providerOf;
import static org.testng.test.osgi.embedded.OsgiFramework.run;

import java.util.Arrays;
import org.osgi.framework.Bundle;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/**
 * testng-asserts used on its own: a framework with no TestNG bundle at all, only the assertions,
 * what they need, and a consumer that asks for them.
 */
public class StandaloneAssertionsTest {
  private OsgiFramework framework;
  private Bundle consumer;

  @BeforeClass
  public void startFramework() throws Exception {
    framework = OsgiFramework.start();
    framework.installAndStart(BYTE_BUDDY);
    framework.installAndStart(ASSERTJ);
    framework.installAndStart(TESTNG_ASSERTS);
    consumer = framework.installAndStart(STANDALONE_CONSUMER);
  }

  @AfterClass(alwaysRun = true)
  public void stopFramework() throws Exception {
    if (framework != null) {
      framework.close();
    }
  }

  @Test
  public void noTestngBundleIsInstalled() {
    assertThat(Arrays.stream(framework.bundles()).map(Bundle::getSymbolicName))
        .doesNotContain("org.testng")
        .contains("org.testng.asserts");
    assertThatThrownBy(() -> consumer.loadClass("org.testng.TestNG"))
        .isInstanceOf(ClassNotFoundException.class);
  }

  @Test
  public void consumerRunsAssertionsFromTheAssertionsBundle() throws Exception {
    assertThat(consumer.getState()).isEqualTo(Bundle.ACTIVE);
    assertThat(providerOf(consumer, "org.testng")).isEqualTo("org.testng.asserts");
    assertThat(providerOf(consumer, "org.testng.asserts")).isEqualTo("org.testng.asserts");
    run(consumer, "testng.osgi.consumer.AssertionsOnlyConsumer");
  }
}
