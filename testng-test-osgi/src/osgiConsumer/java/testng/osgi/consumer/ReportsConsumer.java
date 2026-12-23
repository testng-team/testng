package testng.osgi.consumer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.testng.TestNG;

/**
 * Runs {@link NoAssertionsSampleTest} with the default reporters, and checks that each kind of
 * report is written (#3025).
 */
public class ReportsConsumer implements Runnable {

  private static final List<String> REPORTS =
      List.of(
          "index.html",
          "jquery.min.js",
          "emailable-report.html",
          "testng-results.xml",
          "testng-failed.xml",
          "junitreports/TEST-" + NoAssertionsSampleTest.class.getName() + ".xml",
          "Command line suite/Command line test.html",
          "Command line suite/Command line test.xml");

  @Override
  public void run() {
    try {
      Path output = Files.createTempDirectory("osgi-reports");
      TestNG testng = new TestNG();
      testng.setVerbose(0);
      testng.setOutputDirectory(output.toString());
      testng.setTestClasses(new Class<?>[] {NoAssertionsSampleTest.class});
      testng.run();

      List<String> missing =
          REPORTS.stream().filter(report -> !isWritten(output.resolve(report))).toList();
      if (!missing.isEmpty()) {
        try (Stream<Path> files = Files.walk(output)) {
          throw new IllegalStateException("missing " + missing + " among " + files.toList());
        }
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static boolean isWritten(Path report) {
    try {
      return Files.isRegularFile(report) && Files.size(report) > 0;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
