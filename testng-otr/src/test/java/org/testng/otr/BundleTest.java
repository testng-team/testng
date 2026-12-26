package org.testng.otr;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.jar.JarFile;
import org.apache.felix.framework.FrameworkFactory;
import org.osgi.framework.Bundle;
import org.osgi.framework.Constants;
import org.osgi.framework.launch.Framework;
import org.testng.annotations.Test;

/** The jar is a bundle that resolves next to TestNG and the bundles of Open Test Reporting. */
public class BundleTest {

  @Test
  public void theBundleRunsTheListener() throws Exception {
    Path folder = Files.createTempDirectory("testng-otr");
    Path file = folder.resolve("report.xml");
    Framework framework =
        new FrameworkFactory()
            .newFramework(
                Map.of(
                    Constants.FRAMEWORK_STORAGE,
                    folder.resolve("felix").toString(),
                    // The bundle of slf4j needs a service loader mediator. Use the class path.
                    Constants.FRAMEWORK_SYSTEMPACKAGES_EXTRA,
                    "org.slf4j;version=\"2.0.0\"",
                    // Do not let a bundle see the TestNG that runs this test.
                    "felix.bootdelegation.implicit",
                    "false"));
    framework.start();
    try {
      List<Bundle> bundles = new ArrayList<>();
      for (String jar : System.getProperty("testng.otr.jars").split(File.pathSeparator, -1)) {
        if (isNeeded(jar)) {
          bundles.add(framework.getBundleContext().installBundle(new File(jar).toURI().toString()));
        }
      }
      for (Bundle bundle : bundles) {
        bundle.start();
      }
      Bundle otr =
          bundles.stream()
              .filter(bundle -> "org.testng.otr".equals(bundle.getSymbolicName()))
              .findFirst()
              .orElseThrow();
      Class<?> listenerType = otr.loadClass(OpenTestReportListener.class.getName());
      assertThat(listenerType).isNotEqualTo(OpenTestReportListener.class);
      Object listener = listenerType.getConstructor(Path.class).newInstance(file);
      listenerType.getMethod("onExecutionStart").invoke(listener);
      listenerType.getMethod("onExecutionFinish").invoke(listener);
    } finally {
      framework.stop();
      framework.waitForStop(30_000);
    }

    assertThat(Report.read(file, 0).nodes()).isEmpty();
  }

  private static boolean isNeeded(String path) throws Exception {
    try (JarFile jar = new JarFile(path)) {
      String name = jar.getManifest().getMainAttributes().getValue(Constants.BUNDLE_SYMBOLICNAME);
      return name != null
          && (name.startsWith("org.testng") || name.startsWith("org.opentest4j.reporting"));
    }
  }
}
