package org.testng.internal.reporters;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.testng.IReporter;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.internal.reporters.samples.FailingSample;
import org.testng.listeners.samples.testng1232.TestListenerFor1232;
import org.testng.reporters.EmailableReporter2;
import org.testng.reporters.FailedReporter;
import org.testng.reporters.JUnitReportReporter;
import org.testng.reporters.PerSuiteXMLReporter;
import org.testng.reporters.XMLReporter;
import org.testng.reporters.jq.Main;

/** Checks which default reporters TestNG adds, with and without the testng-reporters module. */
public class DefaultReportersTest {

  @DataProvider
  public Object[][] resultFiles() {
    return new Object[][] {{false, XMLReporter.class}, {true, PerSuiteXMLReporter.class}};
  }

  @Test(dataProvider = "resultFiles", description = "GITHUB-3025")
  public void aDefaultRunHasTheReportersOfBothModules(
      boolean resultsPerSuite, Class<? extends IReporter> xmlReporter) throws IOException {
    Path output = Files.createTempDirectory("default-reporters");
    TestNG testng = new TestNG();
    testng.setVerbose(0);
    testng.setOutputDirectory(output.toString());
    testng.setGenerateResultsPerSuite(resultsPerSuite);
    // META-INF/services of the test resources registers this listener, which is also a reporter.
    testng.setListenersToSkipFromBeingWiredInViaServiceLoaders(TestListenerFor1232.class.getName());
    testng.setTestClasses(new Class<?>[] {FailingSample.class});
    testng.run();

    assertThat(testng.getReporters().stream().map(Object::getClass))
        .containsExactlyInAnyOrder(
            FailedReporter.class,
            Main.class,
            xmlReporter,
            EmailableReporter2.class,
            JUnitReportReporter.class);
  }

  @Test(description = "GITHUB-3025")
  public void testngCoreAloneStillWritesTheFailedSuite() throws Exception {
    Path output = Files.createTempDirectory("core-alone");
    ClassLoader before = Thread.currentThread().getContextClassLoader();
    try (URLClassLoader coreAlone =
        new URLClassLoader(classPathWithoutReporters(), ClassLoader.getPlatformClassLoader())) {
      // TestNG searches the context class loader for the listeners of META-INF/services.
      Thread.currentThread().setContextClassLoader(coreAlone);
      Class<?> testngClass = coreAlone.loadClass(TestNG.class.getName());
      Object testng = testngClass.getConstructor().newInstance();
      testngClass.getMethod("setVerbose", int.class).invoke(testng, 0);
      testngClass.getMethod("setOutputDirectory", String.class).invoke(testng, output.toString());
      Class<?>[] tests = {coreAlone.loadClass(FailingSample.class.getName())};
      testngClass.getMethod("setTestClasses", Class[].class).invoke(testng, (Object) tests);
      testngClass.getMethod("run").invoke(testng);

      assertThat(testngClass.getMethod("getStatus").invoke(testng)).isEqualTo(1);
    } finally {
      Thread.currentThread().setContextClassLoader(before);
    }

    try (Stream<Path> files = Files.walk(output)) {
      assertThat(files.filter(Files::isRegularFile).map(output::relativize))
          .containsExactlyInAnyOrder(
              Path.of("testng-failed.xml"), Path.of("Command line suite", "testng-failed.xml"));
    }
  }

  private static URL[] classPathWithoutReporters() throws IOException {
    List<URL> urls = new ArrayList<>();
    int left = 0;
    for (String entry : System.getProperty("java.class.path").split(File.pathSeparator, -1)) {
      if (entry.contains(File.separator + "testng-reporters" + File.separator)) {
        left++;
      } else {
        urls.add(Path.of(entry).toUri().toURL());
      }
    }
    assertThat(left).as("class path entries of testng-reporters").isPositive();
    return urls.toArray(new URL[0]);
  }
}
