package org.testng.otr;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.opentest4j.reporting.tooling.core.validator.Severity;
import org.opentest4j.reporting.tooling.core.validator.ValidationResult;
import org.testng.ITestNGListener;
import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.otr.samples.ConfigurationFailureSample;
import org.testng.otr.samples.CountedValuesSample;
import org.testng.otr.samples.OutcomesSample;
import org.testng.otr.samples.PassSample;
import org.testng.otr.samples.RetrySample;

/** The report must not change a run, also when it cannot write its file. */
public class ReportFailureTest {

  /** What TestNG says about a run. */
  private record Run(int exitCode, List<String> results) {}

  @DataProvider
  public Object[][] listeners() throws IOException {
    Path folder = Files.createTempDirectory("testng-otr");
    Path file = Files.createFile(folder.resolve("file"));
    return new Object[][] {
      {"a report that works", new OpenTestReportListener(folder.resolve("report.xml"))},
      {"the file is a folder", new OpenTestReportListener(folder)},
      {"the parent is a file", new OpenTestReportListener(file.resolve("report.xml"))},
      {"the disk is full from the start", failingAfter(0)},
      {"the disk is full in the middle", failingAfter(20)},
    };
  }

  @Test(dataProvider = "listeners")
  public void aRunDoesNotChange(String description, ITestNGListener listener) {
    assertThat(run(listener)).as(description).isEqualTo(run(new ITestNGListener() {}));
  }

  @Test
  public void theWriterStopsAfterTheFirstError() {
    AtomicInteger errors = new AtomicInteger();
    run(failing(20, errors));
    // One for the event, and maybe one when the writer closes the file.
    assertThat(errors.get()).isBetween(1, 2);
  }

  /** The code of the user must not run for a report that nobody can read. */
  @Test
  public void nothingRendersTheValuesAfterAnError() {
    System.setProperty(OpenTestReportListener.PARAMETERS_PROPERTY, "true");
    try {
      CountedValuesSample.rendered.set(0);
      run(failing(1000, new AtomicInteger()), CountedValuesSample.class);
      // Three rows: each one has a parameter and an exception.
      assertThat(CountedValuesSample.rendered).hasValue(6);

      for (int writes : new int[] {0, 3}) {
        CountedValuesSample.rendered.set(0);
        run(failing(writes, new AtomicInteger()), CountedValuesSample.class);
        assertThat(CountedValuesSample.rendered).as("after %s events", writes).hasValue(0);
      }
    } finally {
      System.clearProperty(OpenTestReportListener.PARAMETERS_PROPERTY);
    }
  }

  @Test
  public void aListenerWritesOneReportForEachRun() throws Exception {
    Path file = Files.createTempDirectory("testng-otr").resolve("new/folders/report.xml");
    OpenTestReportListener listener = new OpenTestReportListener(file);
    run(listener, OutcomesSample.class);
    run(listener, PassSample.class);

    Report report = Report.read(file, 0);
    assertThat(report.invocations()).extracting(Report.Node::name).containsExactly("passes");
  }

  /** The last check on the tests of this module: a wrong extension element is an error. */
  @Test
  public void theValidatorChecksTheExtension() throws Exception {
    Report report = Report.of(RetrySample.class);
    String events = Files.readString(report.eventsFile);
    for (String wrong :
        List.of(
            events.replace("history=\"COMPLETE\"", "history=\"MAYBE\""),
            events.replace("kind=\"SUITE\"", ""),
            events.replace("retried=\"true\"", "retried=\"true\" other=\"1\""))) {
      assertThat(wrong).isNotEqualTo(events);
      Path file = Files.writeString(report.eventsFile.resolveSibling("wrong.xml"), wrong);
      ValidationResult result = Report.validate(file);
      assertThat(result.count(Severity.ERROR)).isPositive();
    }
  }

  private static Run run(ITestNGListener listener) {
    return run(listener, OutcomesSample.class, RetrySample.class, ConfigurationFailureSample.class);
  }

  private static Run run(ITestNGListener listener, Class<?>... classes) {
    TestNG testng = Report.newTestNG();
    testng.setTestClasses(classes);
    TestListenerAdapter results = new TestListenerAdapter();
    testng.addListener(results);
    testng.addListener(listener);
    testng.run();
    return new Run(
        testng.getStatus(),
        java.util.stream.Stream.of(
                results.getPassedTests(),
                results.getFailedTests(),
                results.getSkippedTests(),
                results.getConfigurationFailures())
            .flatMap(List::stream)
            .map(ReportFailureTest::describe)
            .sorted()
            .toList());
  }

  private static String describe(ITestResult result) {
    return result.getName() + " " + result.getStatus() + " " + result.wasRetried();
  }

  private static OpenTestReportListener failingAfter(int writes) {
    return failing(writes, new AtomicInteger());
  }

  private static OpenTestReportListener failing(int writes, AtomicInteger errors) {
    return new OpenTestReportListener(
        "a full disk",
        () ->
            new Writer() {
              private final Writer kept = new StringWriter();
              private int flushes;

              @Override
              public void write(char[] buffer, int offset, int length) throws IOException {
                kept.write(buffer, offset, length);
              }

              @Override
              public void flush() throws IOException {
                if (++flushes > writes) {
                  errors.incrementAndGet();
                  throw new IOException("No space left on device");
                }
              }

              @Override
              public void close() {}
            });
  }
}
