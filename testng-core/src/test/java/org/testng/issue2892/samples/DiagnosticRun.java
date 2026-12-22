package org.testng.issue2892.samples;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.testng.IReporter;
import org.testng.ISuite;
import org.testng.TestNG;
import org.testng.xml.XmlSuite;
import org.testng.xml.internal.Parser;
import test.dataprovider.issue128.GitHub128Sample;

/** The child process of the test. It makes TestNG report the problem that its argument names. */
public class DiagnosticRun {

  public static void main(String[] args) throws Exception {
    switch (args[0]) {
      case "reporter":
        run(1, PassingSample.class, new FailingReporter());
        break;
      case "parameters":
        run(1, GitHub128Sample.class, null);
        break;
      case "unnamed":
        run(2, UnnamedSample.class, null);
        break;
      case "threadCount":
        new XmlSuite().getDataProviderThreadCount();
        break;
      case "junit":
        String suite = "<suite name=\"S\" junit=\"true\"><test name=\"T\"/></suite>";
        new Parser(new ByteArrayInputStream(suite.getBytes(StandardCharsets.UTF_8))).parse();
        break;
      case "dtd":
        resolveTheDtdWithoutItsResource();
        break;
      default:
        throw new IllegalArgumentException(args[0]);
    }
  }

  private static void run(int verbose, Class<?> testClass, @Nullable IReporter reporter) {
    TestNG testng = new TestNG(false);
    testng.setVerbose(verbose);
    testng.setTestClasses(new Class<?>[] {testClass});
    if (reporter != null) {
      testng.addListener(reporter);
    }
    testng.run();
  }

  /**
   * Loads TestNG again, in a class loader that hides the DTD from the first lookup. TestNG then
   * reports that it downloads the DTD. The download code looks on the class path once more, and
   * finds the DTD there, so this run needs no network.
   */
  private static void resolveTheDtdWithoutItsResource() throws Exception {
    String[] entries =
        System.getProperty("java.class.path").split(Pattern.quote(File.pathSeparator), -1);
    URL[] urls = new URL[entries.length];
    for (int i = 0; i < entries.length; i++) {
      urls[i] = Path.of(entries[i]).toUri().toURL();
    }
    try (URLClassLoader loader = new HidingClassLoader(urls)) {
      Thread.currentThread().setContextClassLoader(ClassLoader.getPlatformClassLoader());
      Class<?> handler = loader.loadClass("org.testng.xml.TestNGContentHandler");
      Object instance = handler.getConstructor(String.class, boolean.class).newInstance("s", false);
      handler
          .getMethod("resolveEntity", String.class, String.class)
          .invoke(instance, null, "https://testng.org/testng-1.0.dtd");
    }
  }

  private static final class HidingClassLoader extends URLClassLoader {

    private boolean hidden;

    private HidingClassLoader(URL[] urls) {
      super(urls, ClassLoader.getPlatformClassLoader());
    }

    @Override
    public @Nullable URL getResource(String name) {
      if (!hidden && name.equals(Parser.TESTNG_DTD)) {
        hidden = true;
        return null;
      }
      return super.getResource(name);
    }
  }

  /** A reporter that throws, as a reporter of a user can. */
  public static class FailingReporter implements IReporter {

    @Override
    public void generateReport(
        List<XmlSuite> xmlSuites, List<ISuite> suites, String outputDirectory) {
      throw new IllegalStateException("the report is lost");
    }

    @Override
    public String toString() {
      return "FailingReporter";
    }
  }
}
