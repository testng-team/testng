package org.testng.issue2892.samples;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.testng.IReporter;
import org.testng.ISuite;
import org.testng.TestNG;
import org.testng.xml.TestNGContentHandler;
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
        resolveTheDtd();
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

  /** Resolves the DTD of a suite file. The stub answers the download, so no network is needed. */
  private static void resolveTheDtd() throws Exception {
    URL.setURLStreamHandlerFactory(protocol -> "https".equals(protocol) ? new Stub() : null);
    new TestNGContentHandler("suite.xml", false)
        .resolveEntity(null, "https://testng.org/testng-1.0.dtd");
  }

  /** Answers each request with an empty document. */
  private static final class Stub extends URLStreamHandler {

    @Override
    protected URLConnection openConnection(URL url) {
      return new URLConnection(url) {
        @Override
        public void connect() {}

        @Override
        public InputStream getInputStream() {
          return InputStream.nullInputStream();
        }
      };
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
