package org.testng.reporters;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.testng.ISuite;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.annotations.Test;

/** What the JUnit XML listener writes, and what it does when producing its report fails. */
public class JUnitXMLReporterTest {

  @Test(description = "GITHUB-3827: one instance that several tests share reports each one apart")
  public void aSharedInstanceWritesEachResultToTheReportOfItsOwnTest() throws IOException {
    Path dir = Files.createTempDirectory("testng-junit-xml-");
    ITestContext t1 = context("T1", dir);
    ITestContext t2 = context("T2", dir);
    JUnitXMLReporter reporter = new JUnitXMLReporter();

    // The order of parallel="tests" with a listener from -listener: T1 has results when T2
    // finishes, and T1 finishes last.
    reporter.onConfigurationFailure(result(t1, "setUp", false, ITestResult.FAILURE));
    reporter.onTestSuccess(result(t1, "aFast", true, ITestResult.SUCCESS));
    reporter.onTestFailure(result(t2, "bOne", true, ITestResult.FAILURE));
    reporter.onFinish(t2);
    reporter.onTestSuccess(result(t1, "aSlow", true, ITestResult.SUCCESS));
    reporter.onFinish(t1);

    String first = new String(Files.readAllBytes(dir.resolve("T1.xml")), StandardCharsets.UTF_8);
    String second = new String(Files.readAllBytes(dir.resolve("T2.xml")), StandardCharsets.UTF_8);
    assertThat(first)
        .contains("name=\"setUp\"", "name=\"aFast\"", "name=\"aSlow\"")
        .contains("tests=\"2\"", "failures=\"0\"")
        .doesNotContain("name=\"bOne\"");
    assertThat(second)
        .contains("name=\"bOne\"", "tests=\"1\"", "failures=\"1\"")
        .doesNotContain("name=\"setUp\"", "name=\"aFast\"", "name=\"aSlow\"");
  }

  @Test(
      description = "GITHUB-3827: a result for a test whose report is written goes to the next one")
  public void aResultForAFinishedTestGoesToTheNextReport() throws IOException {
    Path dir = Files.createTempDirectory("testng-junit-xml-");
    ITestContext t1 = context("T1", dir);
    ITestContext t2 = context("T2", dir);
    JUnitXMLReporter reporter = new JUnitXMLReporter();

    // An @AfterSuite method runs after its test finished, and its result carries that test.
    reporter.onTestSuccess(result(t1, "aTest", true, ITestResult.SUCCESS));
    reporter.onFinish(t1);
    reporter.onConfigurationFailure(result(t1, "tearDownSuite", false, ITestResult.FAILURE));
    reporter.onTestSuccess(result(t2, "bTest", true, ITestResult.SUCCESS));
    reporter.onFinish(t2);

    String first = new String(Files.readAllBytes(dir.resolve("T1.xml")), StandardCharsets.UTF_8);
    String second = new String(Files.readAllBytes(dir.resolve("T2.xml")), StandardCharsets.UTF_8);
    assertThat(first).contains("name=\"aTest\"").doesNotContain("name=\"tearDownSuite\"");
    assertThat(second).contains("name=\"tearDownSuite\"", "name=\"bTest\"");
  }

  @Test(
      description =
          "GITHUB-3827: two reports that are written at once do not both take a result for the next"
              + " report")
  public void aResultForTheNextReportGoesToOnlyOneOfTwoReportsWrittenAtOnce() throws Exception {
    Path dir = Files.createTempDirectory("testng-junit-xml-");
    ITestContext t1 = context("T1", dir);
    ITestContext t2 = context("T2", dir);
    ITestContext t3 = context("T3", dir);
    JUnitXMLReporter reporter = new JUnitXMLReporter();
    reporter.onTestSuccess(result(t1, "aTest", true, ITestResult.SUCCESS));
    reporter.onFinish(t1);
    // A failed @AfterSuite method of the suite of T1, which goes to the next report.
    reporter.onConfigurationFailure(result(t1, "tearDownSuite", false, ITestResult.FAILURE));
    reporter.onTestSuccess(result(t2, "bTest", true, ITestResult.SUCCESS));
    reporter.onTestSuccess(result(t3, "cTest", true, ITestResult.SUCCESS));

    // T2 and T3 finish at the same time: the report of T2 is held while it is being written, and
    // T3 writes its report in the meantime.
    CountDownLatch writing = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    holdTheWriteOf(t2, dir, writing, release);
    ExecutorService executor = Executors.newSingleThreadExecutor();
    try {
      Future<?> finishOfT2 = executor.submit(() -> reporter.onFinish(t2));
      assertThat(writing.await(10, TimeUnit.SECONDS)).isTrue();
      reporter.onFinish(t3);
      release.countDown();
      finishOfT2.get(10, TimeUnit.SECONDS);
    } finally {
      release.countDown();
      executor.shutdownNow();
    }

    String second = new String(Files.readAllBytes(dir.resolve("T2.xml")), StandardCharsets.UTF_8);
    String third = new String(Files.readAllBytes(dir.resolve("T3.xml")), StandardCharsets.UTF_8);
    assertThat(second).contains("name=\"tearDownSuite\"", "name=\"bTest\"");
    assertThat(third).contains("name=\"cTest\"").doesNotContain("name=\"tearDownSuite\"");
  }

  @Test(
      description =
          "GITHUB-3827: a result that comes for a test while its report is written goes to the next"
              + " report")
  public void aResultThatComesWhileTheReportOfItsTestIsWrittenGoesToTheNextReport()
      throws Exception {
    Path dir = Files.createTempDirectory("testng-junit-xml-");
    ITestContext t1 = context("T1", dir);
    ITestContext t2 = context("T2", dir);
    JUnitXMLReporter reporter = new JUnitXMLReporter();
    reporter.onTestSuccess(result(t1, "aTest", true, ITestResult.SUCCESS));

    CountDownLatch writing = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    holdTheWriteOf(t1, dir, writing, release);
    ExecutorService executor = Executors.newSingleThreadExecutor();
    try {
      Future<?> finishOfT1 = executor.submit(() -> reporter.onFinish(t1));
      assertThat(writing.await(10, TimeUnit.SECONDS)).isTrue();
      // The results of T1 are already in its report, so this one must go to the next report.
      reporter.onConfigurationFailure(result(t1, "tearDownSuite", false, ITestResult.FAILURE));
      release.countDown();
      finishOfT1.get(10, TimeUnit.SECONDS);
    } finally {
      release.countDown();
      executor.shutdownNow();
    }
    reporter.onTestSuccess(result(t2, "bTest", true, ITestResult.SUCCESS));
    reporter.onFinish(t2);

    String first = new String(Files.readAllBytes(dir.resolve("T1.xml")), StandardCharsets.UTF_8);
    String second = new String(Files.readAllBytes(dir.resolve("T2.xml")), StandardCharsets.UTF_8);
    assertThat(first).contains("name=\"aTest\"").doesNotContain("name=\"tearDownSuite\"");
    assertThat(second).contains("name=\"tearDownSuite\"", "name=\"bTest\"");
  }

  /**
   * Holds the first write of the report of a test until {@code release} opens. The report asks for
   * the output directory once its document is built, before it writes the file.
   */
  private static void holdTheWriteOf(
      ITestContext context, Path outputDirectory, CountDownLatch writing, CountDownLatch release) {
    AtomicBoolean held = new AtomicBoolean();
    doAnswer(
            invocation -> {
              if (held.compareAndSet(false, true)) {
                writing.countDown();
                if (!release.await(10, TimeUnit.SECONDS)) {
                  throw new IllegalStateException("The test did not release the write");
                }
              }
              return outputDirectory.toString();
            })
        .when(context)
        .getOutputDirectory();
  }

  private static ITestContext context(String name, Path outputDirectory) {
    ISuite suite = mock(ISuite.class);
    when(suite.getName()).thenReturn("S");
    ITestContext context = mock(ITestContext.class);
    when(context.getName()).thenReturn(name);
    when(context.getSuite()).thenReturn(suite);
    when(context.getExcludedMethods()).thenReturn(Collections.emptyList());
    when(context.getAllTestMethods()).thenReturn(new ITestNGMethod[0]);
    when(context.getStartInstant()).thenReturn(Instant.EPOCH);
    when(context.getEndInstant()).thenReturn(Instant.EPOCH);
    when(context.getOutputDirectory()).thenReturn(outputDirectory.toString());
    return context;
  }

  private static ITestResult result(ITestContext context, String name, boolean test, int status) {
    ITestNGMethod method = mock(ITestNGMethod.class);
    when(method.getMethodName()).thenReturn(name);
    when(method.isTest()).thenReturn(test);
    doReturn(JUnitXMLReporterTest.class).when(method).getRealClass();
    ITestResult result = mock(ITestResult.class);
    when(result.getTestContext()).thenReturn(context);
    when(result.getMethod()).thenReturn(method);
    when(result.getName()).thenReturn(name);
    when(result.getStatus()).thenReturn(status);
    return result;
  }

  @Test(description = "An Error while the report is produced costs the report, not the run")
  public void anErrorWhileProducingTheReportIsReportedAndNotRaised() {
    // This class is a listener, which TestRunner calls with nothing around it, so anything raised
    // out of generateReport ends the run -- and the catch there named RuntimeException, which an
    // OutOfMemoryError from toXML() is not.
    //
    // The Error is raised on the one argument of the write that the context supplies, because it
    // is evaluated inside the same try as toXML() and it is the seam a test can reach. It is the
    // first argument, so nothing after it -- the file name, the document -- is ever asked for.
    ITestContext context = mock(ITestContext.class);
    when(context.getName()).thenReturn("erroring");
    when(context.getExcludedMethods()).thenReturn(Collections.emptyList());
    when(context.getAllTestMethods()).thenReturn(new ITestNGMethod[0]);
    when(context.getStartInstant()).thenReturn(Instant.EPOCH);
    when(context.getEndInstant()).thenReturn(Instant.EPOCH);
    when(context.getOutputDirectory()).thenThrow(new OutOfMemoryError("Java heap space"));
    JUnitXMLReporter reporter = new JUnitXMLReporter();

    // The report is logged as lost, not asserted on here: the test logger caches its stream at
    // start-up, so nothing in-process can read it back. BrokenSpillTest reads the message from a
    // child JVM's output, which is what covers that half.
    assertThatCode(() -> reporter.generateReport(context)).doesNotThrowAnyException();
  }
}
