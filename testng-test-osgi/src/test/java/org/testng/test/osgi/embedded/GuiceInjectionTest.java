package org.testng.test.osgi.embedded;

import static org.assertj.core.api.Assertions.assertThat;
import static org.testng.test.osgi.embedded.OsgiFramework.AOP_ALLIANCE;
import static org.testng.test.osgi.embedded.OsgiFramework.FAILURE_ACCESS;
import static org.testng.test.osgi.embedded.OsgiFramework.GUAVA;
import static org.testng.test.osgi.embedded.OsgiFramework.GUICE;
import static org.testng.test.osgi.embedded.OsgiFramework.GUICE_CONSUMER;
import static org.testng.test.osgi.embedded.OsgiFramework.JAKARTA_INJECT;
import static org.testng.test.osgi.embedded.OsgiFramework.JCOMMANDER;
import static org.testng.test.osgi.embedded.OsgiFramework.TESTNG;
import static org.testng.test.osgi.embedded.OsgiFramework.providerOf;
import static org.testng.test.osgi.embedded.OsgiFramework.run;

import java.util.Arrays;
import org.osgi.framework.Bundle;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/**
 * A consumer bundle uses {@code @Guice} with the annotations of {@code jakarta.inject}. The
 * framework holds what Guice 7 needs and no bundle that exports {@code javax.inject}.
 */
public class GuiceInjectionTest {
  private OsgiFramework framework;
  private Bundle testng;
  private Bundle consumer;

  @BeforeClass
  public void startFramework() throws Exception {
    framework = OsgiFramework.start();
    for (String property :
        new String[] {
          JCOMMANDER, FAILURE_ACCESS, GUAVA, AOP_ALLIANCE, JAKARTA_INJECT, GUICE, TESTNG
        }) {
      framework.install(property);
    }
    consumer = framework.install(GUICE_CONSUMER);
    for (Bundle bundle : framework.bundles()) {
      bundle.start();
    }
    testng =
        Arrays.stream(framework.bundles())
            .filter(bundle -> "org.testng".equals(bundle.getSymbolicName()))
            .findFirst()
            .orElseThrow();
  }

  @AfterClass(alwaysRun = true)
  public void stopFramework() throws Exception {
    if (framework != null) {
      framework.close();
    }
  }

  @Test
  public void testngAndItsConsumerUseTheSameGuice() {
    assertThat(providerOf(testng, "com.google.inject")).isEqualTo("com.google.inject");
    assertThat(providerOf(consumer, "com.google.inject")).isEqualTo("com.google.inject");
  }

  @Test
  public void guiceInjectsTheTestClassOfTheConsumer() throws Exception {
    run(consumer, "testng.osgi.consumer.GuiceConsumer");
  }
}
