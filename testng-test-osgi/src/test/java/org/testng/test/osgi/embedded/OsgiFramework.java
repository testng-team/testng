package org.testng.test.osgi.embedded;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.launch.Framework;
import org.osgi.framework.launch.FrameworkFactory;
import org.osgi.framework.namespace.PackageNamespace;
import org.osgi.framework.wiring.BundleWiring;
import org.osgi.framework.wiring.FrameworkWiring;

/**
 * An OSGi framework started in the test JVM with exactly the bundles a scenario installs. The
 * implementation is whichever {@link FrameworkFactory} the test task puts on the classpath: the
 * build runs the same scenarios once with Felix and once with Equinox.
 *
 * <p>Unlike a pax-exam probe, which imports everything dynamically, nothing here can reach a class
 * its manifest does not name, so a wiring mistake in a bundle under test is not masked.
 */
final class OsgiFramework implements AutoCloseable {
  /** System property prefix under which the build passes the file of each bundle it provides. */
  static final String BUNDLE = "testng.osgi.bundle.";

  static final String JCOMMANDER = BUNDLE + "org.jcommander:jcommander";
  static final String TESTNG = BUNDLE + "org.testng:testng";
  static final String TESTNG_CLI = BUNDLE + "org.testng:testng-cli";
  static final String TESTNG_SCRIPT = BUNDLE + "org.testng:testng-script";
  static final String TESTNG_YAML = BUNDLE + "org.testng:testng-yaml";
  static final String SNAKEYAML = BUNDLE + "org.yaml:snakeyaml";
  static final String TESTNG_ASSERTS = BUNDLE + "org.testng:testng-asserts";
  static final String ASSERTJ = BUNDLE + "org.assertj:assertj-core";
  static final String OPENTEST4J = BUNDLE + "org.opentest4j:opentest4j";
  static final String BYTE_BUDDY = BUNDLE + "net.bytebuddy:byte-buddy";
  static final String GUICE = BUNDLE + "com.google.inject:guice";
  static final String JAKARTA_INJECT = BUNDLE + "jakarta.inject:jakarta.inject-api";
  static final String GUAVA = BUNDLE + "com.google.guava:guava";
  static final String FAILURE_ACCESS = BUNDLE + "com.google.guava:failureaccess";
  static final String AOP_ALLIANCE =
      BUNDLE + "org.apache.servicemix.bundles:org.apache.servicemix.bundles.aopalliance";
  static final String GUICE_CONSUMER = "testng.osgi.consumer.guiceJar";
  static final String IMPORT_PACKAGE_CONSUMER = "testng.osgi.consumer.importPackageJar";
  static final String REQUIRE_BUNDLE_CONSUMER = "testng.osgi.consumer.requireBundleJar";
  static final String STANDALONE_CONSUMER = "testng.osgi.consumer.standaloneJar";
  static final String TESTNG_ASSERTS2 = "testng.osgi.asserts2Bundle";
  static final String ASSERTS2_IMPORT_PACKAGE_CONSUMER =
      "testng.osgi.consumer.asserts2ImportPackageJar";
  static final String ASSERTS2_REQUIRE_BUNDLE_CONSUMER =
      "testng.osgi.consumer.asserts2RequireBundleJar";

  private final Path storage;
  private final Framework framework;

  private OsgiFramework(Path storage, Framework framework) {
    this.storage = storage;
    this.framework = framework;
  }

  static OsgiFramework start() throws IOException, BundleException {
    Path storage = Files.createTempDirectory("testng-osgi-");
    // No caller owns the storage until this returns: remove it here if the start fails.
    Framework framework = null;
    try {
      Map<String, String> config = new HashMap<>();
      config.put(Constants.FRAMEWORK_STORAGE, storage.toString());
      config.put(Constants.FRAMEWORK_STORAGE_CLEAN, Constants.FRAMEWORK_STORAGE_CLEAN_ONFIRSTINIT);
      // TestNG imports slf4j-api 2, whose bundle needs a service loader mediator: take it from the
      // test classpath instead.
      config.put(Constants.FRAMEWORK_SYSTEMPACKAGES_EXTRA, "org.slf4j;version=\"2.0.0\"");
      // This JVM's class path holds the TestNG running these tests. Felix would otherwise hand a
      // bundle a class from it whenever a class of that class path is on the call stack, so the
      // TestNG bundle would end up mixing its own classes with that copy. Equinox has no such rule.
      config.put("felix.bootdelegation.implicit", "false");
      Iterator<FrameworkFactory> factories = ServiceLoader.load(FrameworkFactory.class).iterator();
      if (!factories.hasNext()) {
        throw new IllegalStateException("No OSGi framework on the test classpath");
      }
      framework = factories.next().newFramework(config);
      // Each test task names the framework it puts on the class path: make sure it is that one.
      assertThat(framework.getSymbolicName())
          .as("OSGi framework")
          .isEqualTo(System.getProperty("testng.osgi.framework"));
      framework.start();
      return new OsgiFramework(storage, framework);
    } catch (Throwable failure) {
      try {
        if (framework != null) {
          framework.stop();
          framework.waitForStop(TimeUnit.SECONDS.toMillis(30));
        }
        delete(storage);
      } catch (Exception cleanup) {
        failure.addSuppressed(cleanup);
      }
      throw failure;
    }
  }

  /** Installs a bundle from the file the build names in a system property. */
  Bundle install(String property) throws BundleException {
    String path = System.getProperty(property);
    if (path == null) {
      throw new IllegalStateException("System property " + property + " is not set");
    }
    return framework.getBundleContext().installBundle(new File(path).toURI().toString());
  }

  Bundle installAndStart(String property) throws BundleException {
    Bundle bundle = install(property);
    bundle.start();
    return bundle;
  }

  Bundle[] bundles() {
    return framework.getBundleContext().getBundles();
  }

  /** Re-resolves the bundle and those wired to it, and waits until the framework is done. */
  void refresh(Bundle bundle) throws InterruptedException {
    CountDownLatch done = new CountDownLatch(1);
    FrameworkEvent[] outcome = new FrameworkEvent[1];
    framework
        .adapt(FrameworkWiring.class)
        .refreshBundles(
            List.of(bundle),
            event -> {
              outcome[0] = event;
              done.countDown();
            });
    assertThat(done.await(30, TimeUnit.SECONDS)).as("refresh finished").isTrue();
    assertThat(outcome[0].getType())
        .as("refresh outcome: %s", outcome[0].getThrowable())
        .isEqualTo(FrameworkEvent.PACKAGES_REFRESHED);
  }

  /** The bundle that serves {@code packageName} to {@code consumer}. */
  static String providerOf(Bundle consumer, String packageName) {
    return consumer.adapt(BundleWiring.class).getRequiredWires(PackageNamespace.PACKAGE_NAMESPACE)
        .stream()
        .filter(
            w ->
                packageName.equals(
                    w.getCapability().getAttributes().get(PackageNamespace.PACKAGE_NAMESPACE)))
        .map(w -> w.getProvider().getBundle().getSymbolicName())
        .findFirst()
        .orElseThrow(() -> new AssertionError(packageName + " is not imported"));
  }

  /** Loads {@code className} through the consumer bundle and runs it there. */
  static void run(Bundle consumer, String className) throws Exception {
    ((Runnable) consumer.loadClass(className).getDeclaredConstructor().newInstance()).run();
  }

  @Override
  public void close() throws Exception {
    try {
      framework.stop();
      FrameworkEvent stopped = framework.waitForStop(TimeUnit.SECONDS.toMillis(30));
      assertThat(stopped.getType())
          .as("framework stop: %s", stopped.getThrowable())
          .isEqualTo(FrameworkEvent.STOPPED);
    } finally {
      delete(storage);
    }
  }

  private static void delete(Path directory) throws IOException {
    if (!Files.exists(directory)) {
      return;
    }
    try (Stream<Path> paths = Files.walk(directory)) {
      for (Path path : (Iterable<Path>) paths.sorted(Comparator.reverseOrder())::iterator) {
        Files.delete(path);
      }
    }
  }
}
