package org.testng.test.osgi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.ops4j.pax.exam.CoreOptions.bundle;
import static org.ops4j.pax.exam.CoreOptions.options;
import static org.testng.test.osgi.DefaultTestngOsgiOptions.defaultTestngOsgiOptions;

import java.io.File;
import java.util.Arrays;
import org.ops4j.pax.exam.Configuration;
import org.ops4j.pax.exam.Option;
import org.ops4j.pax.exam.spi.reactors.ExamReactorStrategy;
import org.ops4j.pax.exam.spi.reactors.PerClass;
import org.ops4j.pax.exam.testng.listener.PaxExam;
import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;
import org.testng.annotations.Listeners;
import org.testng.annotations.Test;

/**
 * A bundle written against TestNG 7.12.0 keeps working with this build, imports and manifest
 * unchanged (#3643).
 *
 * <p>The pax-exam probe that runs these methods imports everything dynamically, so it would load
 * {@code org.testng.Assert} whatever the TestNG bundle exports. The consumers are separate bundles
 * instead, compiled against the released 7.12.0 jar, with the manifests such a consumer has: one
 * imports the packages, the other requires the bundle. Each one's class is loaded through that
 * bundle and run there, so only its own manifest decides what it can see.
 */
@Listeners(PaxExam.class)
@ExamReactorStrategy(PerClass.class)
public class MigratedConsumerOsgiTest {
  private static final String IMPORT_PACKAGE = "testng.osgi.consumer.importpackage";
  private static final String REQUIRE_BUNDLE = "testng.osgi.consumer.requirebundle";

  @Configuration
  public Option[] config() {
    return options(
        defaultTestngOsgiOptions(),
        consumer("testng.osgi.consumer.importPackageJar"),
        consumer("testng.osgi.consumer.requireBundleJar"));
  }

  private static Option consumer(String property) {
    String path = System.getProperty(property);
    if (path == null) {
      throw new IllegalStateException("System property " + property + " is not set");
    }
    return bundle(new File(path).toURI().toString());
  }

  @Test
  public void importPackageConsumerRunsAssertions() throws Exception {
    runConsumer(IMPORT_PACKAGE);
  }

  @Test
  public void requireBundleConsumerRunsAssertions() throws Exception {
    runConsumer(REQUIRE_BUNDLE);
  }

  private void runConsumer(String symbolicName) throws Exception {
    Bundle consumer =
        Arrays.stream(FrameworkUtil.getBundle(getClass()).getBundleContext().getBundles())
            .filter(b -> symbolicName.equals(b.getSymbolicName()))
            .findFirst()
            .orElseThrow(() -> new AssertionError(symbolicName + " is not installed"));
    // A consumer whose manifest no longer resolves is installed but not active.
    assertThat(consumer.getState()).as(symbolicName + " state").isEqualTo(Bundle.ACTIVE);
    Runnable check =
        (Runnable)
            consumer
                .loadClass("testng.osgi.consumer.AssertionsConsumer")
                .getDeclaredConstructor()
                .newInstance();
    check.run();
  }
}
