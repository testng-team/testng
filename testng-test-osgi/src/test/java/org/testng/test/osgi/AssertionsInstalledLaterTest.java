package org.testng.test.osgi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.apache.felix.framework.Felix;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.wiring.FrameworkWiring;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/**
 * The TestNG bundle requires org.testng.asserts optionally (#3643), so TestNG starts without
 * testng-asserts and AssertJ. An optional requirement is only wired when the bundle resolves:
 * assertions installed afterwards stay out of sight until the TestNG bundle is refreshed. This pins
 * both halves of that contract.
 *
 * <p>Runs its own Felix rather than a pax-exam container: the refresh restarts every bundle wired
 * to TestNG, and the pax-exam probe is one of them. The methods run in order and share the
 * framework.
 */
public class AssertionsInstalledLaterTest {
  private static final String BUNDLE = "testng.osgi.bundle.";
  private static final String CONSUMER_CLASS = "testng.osgi.consumer.AssertionsConsumer";

  private Path storage;
  private Felix framework;
  private Bundle testng;
  private Bundle requireBundleConsumer;
  private Bundle importPackageConsumer;

  @BeforeClass
  public void startFrameworkWithoutAssertions() throws Exception {
    storage = Files.createTempDirectory("felix-assertions-later");
    Map<String, Object> config = new HashMap<>();
    config.put(Constants.FRAMEWORK_STORAGE, storage.toString());
    config.put(Constants.FRAMEWORK_STORAGE_CLEAN, Constants.FRAMEWORK_STORAGE_CLEAN_ONFIRSTINIT);
    // slf4j-api 2 needs a service loader mediator as a bundle; the test classpath has it already.
    config.put(Constants.FRAMEWORK_SYSTEMPACKAGES_EXTRA, "org.slf4j;version=\"2.0.0\"");
    // URL handlers are JVM-wide: leave them to the pax-exam containers sharing this JVM.
    config.put("felix.service.urlhandlers", "false");
    framework = new Felix(config);
    framework.start();
    BundleContext context = framework.getBundleContext();
    install(context, BUNDLE + "org.jcommander:jcommander").start();
    testng = install(context, BUNDLE + "org.testng:testng");
    testng.start();
    requireBundleConsumer = install(context, "testng.osgi.consumer.requireBundleJar");
    requireBundleConsumer.start();
    importPackageConsumer = install(context, "testng.osgi.consumer.importPackageJar");
  }

  @AfterClass(alwaysRun = true)
  public void stopFramework() throws Exception {
    if (framework != null) {
      framework.stop();
      framework.waitForStop(TimeUnit.SECONDS.toMillis(30));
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
    BundleContext context = framework.getBundleContext();
    install(context, BUNDLE + "net.bytebuddy:byte-buddy").start();
    install(context, BUNDLE + "org.assertj:assertj-core").start();
    install(context, BUNDLE + "org.testng:testng-asserts").start();

    // TestNG was resolved before the assertions existed, so it still lacks them.
    assertThatThrownBy(() -> requireBundleConsumer.loadClass("org.testng.Assert"))
        .isInstanceOf(ClassNotFoundException.class);

    refresh(testng);

    assertThat(testng.getState()).isEqualTo(Bundle.ACTIVE);
    run(requireBundleConsumer);
    importPackageConsumer.start();
    run(importPackageConsumer);
  }

  private void refresh(Bundle bundle) throws InterruptedException {
    CountDownLatch done = new CountDownLatch(1);
    framework
        .adapt(FrameworkWiring.class)
        .refreshBundles(
            List.of(bundle),
            event -> {
              if (event.getType() == FrameworkEvent.PACKAGES_REFRESHED) {
                done.countDown();
              }
            });
    assertThat(done.await(30, TimeUnit.SECONDS)).as("refresh finished").isTrue();
  }

  private static void run(Bundle consumer) throws Exception {
    ((Runnable) consumer.loadClass(CONSUMER_CLASS).getDeclaredConstructor().newInstance()).run();
  }

  /** Installs a bundle from the file the build names in a system property. */
  private static Bundle install(BundleContext context, String property) throws BundleException {
    String path = System.getProperty(property);
    if (path == null) {
      throw new IllegalStateException("System property " + property + " is not set");
    }
    return context.installBundle(new File(path).toURI().toString());
  }
}
