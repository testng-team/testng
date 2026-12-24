package org.testng.test.osgi.embedded;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.testng.test.osgi.embedded.OsgiFramework.REQUIRE_BUNDLE_CONSUMER;
import static org.testng.test.osgi.embedded.OsgiFramework.TESTNG;
import static org.testng.test.osgi.embedded.OsgiFramework.TESTNG_SCRIPT;
import static org.testng.test.osgi.embedded.OsgiFramework.run;

import org.osgi.framework.Bundle;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/**
 * GITHUB-3746. The testng-script jar is a fragment of the TestNG bundle. TestNG names the missing
 * artifact without it, and runs the script once the fragment is attached.
 */
public class ScriptFragmentTest {
  private static final String CONSUMER_CLASS = "testng.osgi.consumer.ScriptConsumer";

  private OsgiFramework framework;
  private Bundle testng;
  private Bundle consumer;

  @BeforeClass
  public void startFrameworkWithTestngOnly() throws Exception {
    framework = OsgiFramework.start();
    testng = framework.installAndStart(TESTNG);
    consumer = framework.installAndStart(REQUIRE_BUNDLE_CONSUMER);
  }

  @AfterClass(alwaysRun = true)
  public void stopFramework() throws Exception {
    if (framework != null) {
      framework.close();
    }
  }

  @Test
  public void aScriptNeedsTheFragment() {
    assertThatThrownBy(() -> run(consumer, CONSUMER_CLASS))
        .hasMessageContaining("org.testng:testng-script is missing");
  }

  @Test(dependsOnMethods = "aScriptNeedsTheFragment")
  public void theFragmentRunsTheScript() throws Exception {
    framework.install(TESTNG_SCRIPT);
    framework.refresh(testng);

    // TestNG looks for a script engine with the context class loader. Equinox replaces that class
    // loader, so set the one that sees the engine on the class path of this test.
    Thread thread = Thread.currentThread();
    ClassLoader previous = thread.getContextClassLoader();
    thread.setContextClassLoader(ScriptFragmentTest.class.getClassLoader());
    try {
      run(consumer, CONSUMER_CLASS);
    } finally {
      thread.setContextClassLoader(previous);
    }
  }
}
