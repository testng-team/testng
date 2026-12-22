package org.testng.test.osgi.embedded;

import static org.testng.test.osgi.embedded.OsgiFramework.JCOMMANDER;
import static org.testng.test.osgi.embedded.OsgiFramework.REQUIRE_BUNDLE_CONSUMER;
import static org.testng.test.osgi.embedded.OsgiFramework.TESTNG;
import static org.testng.test.osgi.embedded.OsgiFramework.run;

import org.osgi.framework.Bundle;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/**
 * GITHUB-3025. The default reporters come from a module of their own, which the TestNG bundle
 * includes. A consumer gets their reports without any other bundle.
 */
public class DefaultReportsTest {
  private OsgiFramework framework;
  private Bundle consumer;

  @BeforeClass
  public void startFramework() throws Exception {
    framework = OsgiFramework.start();
    framework.installAndStart(JCOMMANDER);
    framework.installAndStart(TESTNG);
    consumer = framework.installAndStart(REQUIRE_BUNDLE_CONSUMER);
  }

  @AfterClass(alwaysRun = true)
  public void stopFramework() throws Exception {
    if (framework != null) {
      framework.close();
    }
  }

  @Test
  public void aConsumerGetsTheDefaultReports() throws Exception {
    run(consumer, "testng.osgi.consumer.ReportsConsumer");
  }
}
