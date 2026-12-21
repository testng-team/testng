package test.reports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.text.NumberFormat;
import java.text.ParseException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.testng.IReporter;
import org.testng.IResultMap;
import org.testng.ISuite;
import org.testng.ISuiteResult;
import org.testng.ITestContext;
import org.testng.ITestNGListener;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.reporters.EmailableReporter2;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlSuite.ParallelMode;
import test.SimpleBaseTest;
import test.name.BlankNameSample;
import test.name.ITestSample;
import test.reports.issue3038.AnotherTestCaseSample;
import test.reports.issue3038.ExceptionAwareEmailableReporter;
import test.reports.issue3038.TestCaseSample;
import test.reports.issue3038.TestCaseWithConfigProblemSample;
import test.reports.issue3418.FactoryOnlySample;
import test.reports.issue3822.BoundedParallelismSample;

public class EmailableReporterTest extends SimpleBaseTest {
  @Test(dataProvider = "getReporterInstances", priority = 1)
  public void testReportsNameCustomizationViaRunMethodInvocationAndJVMArguments(
      IReporter reporter, String jvm) {
    runTestViaRunMethod(reporter, jvm);
  }

  @Test(dataProvider = "getReporterInstances", priority = 2)
  public void testReportsNameCustomizationViaRunMethodInvocation(IReporter reporter) {
    runTestViaRunMethod(reporter, null /* no jvm arguments */);
  }

  @Test
  public void ensureEmailableReportsDontThrowExceptions() {
    runTest(TestCaseSample.class);
  }

  @Test
  public void ensureEmailableReportsDontThrowExceptionsWhenMultipleClassesAreUsed() {
    runTest(TestCaseSample.class, AnotherTestCaseSample.class);
  }

  @Test
  public void ensureEmailableReportsDontThrowExceptionsWhenConfigsHaveErrors() {
    runTest(
        TestCaseSample.class, TestCaseWithConfigProblemSample.class, AnotherTestCaseSample.class);
  }

  @Test
  public void factoryOnlyResultDoesNotGetInvisibleFillerRow() throws IOException {
    File output = createDirInTempDir("emailable-3418");
    EmailableReporter2 reporter = new EmailableReporter2();
    TestNG testng = create(FactoryOnlySample.class);
    testng.setOutputDirectory(output.getAbsolutePath());
    testng.addListener(reporter);
    testng.run();

    File report = new File(output, reporter.getFileName());
    assertThat(report).exists();
    String html = Files.readString(report.toPath());
    assertThat(html)
        .contains(
            "<table class=\"result\"><tr class=\"param\"><th>Factory Parameter #1</th></tr>"
                + "<tr class=\"param stripe\"><td>alpha</td></tr></table>")
        .doesNotContain("<tr><th class=\"invisible\"/></tr>");
  }

  @Test
  public void emailableReportShowsITestCustomNames() throws IOException {
    File output = createDirInTempDir("emailable-3121");
    EmailableReporter2 reporter = new EmailableReporter2();
    TestNG testng = create(ITestSample.class);
    testng.setOutputDirectory(output.getAbsolutePath());
    testng.addListener(reporter);
    testng.run();

    File report = new File(output, reporter.getFileName());
    assertThat(report).exists();
    String html = Files.readString(report.toPath());
    assertThat(html)
        .contains(
            ">run (test1)</a>",
            ">run (test2)</a>",
            ">run (test3)</a>",
            ">run (test4)</a>",
            ">run (test5)</a>")
        .contains("ITestSample#run (test1)")
        .contains("ITestSample#run (test2)")
        .contains("ITestSample#run (test3)")
        .contains("ITestSample#run (test4)")
        .contains("ITestSample#run (test5)");
  }

  @Test
  public void emailableReportKeepsConfigMethodNameOnITestClass() throws IOException {
    File output = createDirInTempDir("emailable-3121-config");
    EmailableReporter2 reporter = new EmailableReporter2();
    TestNG testng = create(ITestFailingConfigSample.class);
    testng.setOutputDirectory(output.getAbsolutePath());
    testng.addListener(reporter);
    testng.run();

    File report = new File(output, reporter.getFileName());
    assertThat(report).exists();
    String html = Files.readString(report.toPath());
    assertThat(html)
        .contains(">run (custom)</a>")
        .contains("ITestFailingConfigSample#run (custom)")
        .contains(">tearDown</a>")
        .contains("ITestFailingConfigSample#tearDown")
        .doesNotContain(">custom</a>")
        .doesNotContain("tearDown (custom)")
        .doesNotContain("ITestFailingConfigSample#tearDown (");
  }

  @Test
  public void emailableReportFallsBackWhenITestNameIsBlank() throws IOException {
    File output = createDirInTempDir("emailable-3121-blank");
    EmailableReporter2 reporter = new EmailableReporter2();
    TestNG testng = create(BlankNameSample.class);
    testng.setOutputDirectory(output.getAbsolutePath());
    testng.addListener(reporter);
    testng.run();

    File report = new File(output, reporter.getFileName());
    assertThat(report).exists();
    String html = Files.readString(report.toPath());
    assertThat(html)
        .contains(">test</a>")
        .contains("BlankNameSample#test")
        .doesNotContain("BlankNameSample#test ()")
        .doesNotContain(">()</a>");
  }

  private static final Pattern TOTAL_TIME =
      Pattern.compile(
          "<tr><th>Total</th>.*<th class=\"num\">([^<]*)</th><th colspan=\"2\"></th></tr>");

  @Test
  public void emailableReportTotalDurationForParallelTestsIsElapsedInterval() throws IOException {
    File output = createDirInTempDir("emailable-parallel-interval");
    EmailableReporter2 reporter = new EmailableReporter2();
    reporter.generateReport(
        Collections.emptyList(),
        List.of(
            suiteWithTests(
                "parallel",
                ParallelMode.TESTS,
                context("first", 0, 1_000),
                context("second", 500, 3_000))),
        output.getAbsolutePath());

    assertThat(totalTime(reporter, output)).isEqualTo(formatDuration(3_000));
  }

  @Test
  public void emailableReportTotalDurationCoversSeveralParallelWaves() throws IOException {
    File output = createDirInTempDir("emailable-parallel-waves");
    EmailableReporter2 reporter = new EmailableReporter2();
    reporter.generateReport(
        Collections.emptyList(),
        List.of(
            suiteWithTests(
                "parallel",
                ParallelMode.TESTS,
                context("first", 0, 3_000),
                context("second", 0, 3_000),
                context("third", 3_000, 6_000))),
        output.getAbsolutePath());

    assertThat(totalTime(reporter, output)).isEqualTo(formatDuration(6_000));
  }

  @Test
  public void emailableReportTotalDurationWithBoundedParallelismIsElapsedInterval()
      throws IOException, ParseException {
    File output = createDirInTempDir("emailable-parallel-bounded");
    XmlSuite xmlSuite = createXmlSuite("bounded");
    xmlSuite.setParallel(ParallelMode.TESTS);
    xmlSuite.setThreadCount(2);
    for (String name : List.of("first", "second", "third")) {
      createXmlTest(xmlSuite, name, BoundedParallelismSample.class);
    }
    EmailableReporter2 reporter = new EmailableReporter2();
    List<ITestContext> contexts = Collections.synchronizedList(new ArrayList<>());
    TestListenerAdapter listener =
        new TestListenerAdapter() {
          @Override
          public void onFinish(ITestContext context) {
            contexts.add(context);
          }
        };
    TestNG testng = create(xmlSuite);
    testng.setOutputDirectory(output.getAbsolutePath());
    testng.addListener(reporter);
    testng.addListener(listener);
    testng.run();

    assertThat(testng.getStatus()).isZero();
    assertThat(contexts).hasSize(3);
    Instant earliestStart = null;
    Instant latestEnd = null;
    for (ITestContext context : contexts) {
      Instant start = context.getStartInstant();
      Instant end = Objects.requireNonNull(context.getEndInstant());
      earliestStart =
          earliestStart == null || start.isBefore(earliestStart) ? start : earliestStart;
      latestEnd = latestEnd == null || end.isAfter(latestEnd) ? end : latestEnd;
    }
    long elapsed =
        Duration.between(Objects.requireNonNull(earliestStart), Objects.requireNonNull(latestEnd))
            .toMillis();
    assertThat(elapsed).isGreaterThanOrEqualTo(6_000L);
    long duration =
        NumberFormat.getIntegerInstance().parse(totalTime(reporter, output)).longValue();
    assertThat(duration).isEqualTo(elapsed);
  }

  @Test
  public void emailableReportTotalDurationAddsSequentialSuiteToParallelElapsed()
      throws IOException {
    File output = createDirInTempDir("emailable-mixed-duration");
    EmailableReporter2 reporter = new EmailableReporter2();
    reporter.generateReport(
        Collections.emptyList(),
        List.of(
            suiteWithTests(
                "parallel",
                ParallelMode.TESTS,
                context("first", 0, 1_000),
                context("second", 500, 3_000)),
            suiteWithTests("sequential", ParallelMode.NONE, context("third", 10_000, 12_000))),
        output.getAbsolutePath());

    assertThat(totalTime(reporter, output)).isEqualTo(formatDuration(5_000));
  }

  @Test
  public void emailableReportTotalDurationIgnoresEmptyParallelSuite() throws IOException {
    File output = createDirInTempDir("emailable-parallel-empty");
    EmailableReporter2 reporter = new EmailableReporter2();
    reporter.generateReport(
        Collections.emptyList(),
        List.of(
            suiteWithTests("empty", ParallelMode.TESTS),
            suiteWithTests(
                "sequential",
                ParallelMode.NONE,
                context("first", 0, 1_000),
                context("second", 2_000, 3_500))),
        output.getAbsolutePath());

    assertThat(totalTime(reporter, output)).isEqualTo(formatDuration(2_500));
  }

  private static String totalTime(EmailableReporter2 reporter, File output) throws IOException {
    String html = Files.readString(new File(output, reporter.getFileName()).toPath());
    Matcher matcher = TOTAL_TIME.matcher(html);
    assertThat(matcher.find()).isTrue();
    return matcher.group(1);
  }

  private static String formatDuration(long duration) {
    return NumberFormat.getNumberInstance().format(duration);
  }

  private static ITestContext context(String name, long startMillis, long endMillis) {
    ITestContext context = mock(ITestContext.class);
    IResultMap emptyResults = mock(IResultMap.class);
    when(emptyResults.getAllResults()).thenReturn(Collections.emptySet());
    when(context.getName()).thenReturn(name);
    when(context.getStartInstant()).thenReturn(Instant.EPOCH.plusMillis(startMillis));
    when(context.getEndInstant()).thenReturn(Instant.EPOCH.plusMillis(endMillis));
    when(context.getPassedTests()).thenReturn(emptyResults);
    when(context.getFailedTests()).thenReturn(emptyResults);
    when(context.getSkippedTests()).thenReturn(emptyResults);
    when(context.getSkippedConfigurations()).thenReturn(emptyResults);
    when(context.getFailedConfigurations()).thenReturn(emptyResults);
    when(context.getIncludedGroups()).thenReturn(new String[0]);
    when(context.getExcludedGroups()).thenReturn(new String[0]);
    return context;
  }

  private static ISuite suiteWithTests(String name, ParallelMode mode, ITestContext... contexts) {
    XmlSuite xmlSuite = new XmlSuite();
    xmlSuite.setName(name);
    xmlSuite.setParallel(mode);
    ISuite suite = mock(ISuite.class);
    when(suite.getName()).thenReturn(name);
    when(suite.getXmlSuite()).thenReturn(xmlSuite);
    Map<String, ISuiteResult> results = new LinkedHashMap<>();
    for (int i = 0; i < contexts.length; i++) {
      ISuiteResult suiteResult = mock(ISuiteResult.class);
      when(suiteResult.getTestContext()).thenReturn(contexts[i]);
      results.put("test" + i, suiteResult);
    }
    when(suite.getResults()).thenReturn(results);
    return suite;
  }

  private static void runTest(Class<?>... classes) {
    TestNG testng = create(classes);
    ExceptionAwareEmailableReporter reporter = new ExceptionAwareEmailableReporter();
    testng.addListener(reporter);
    testng.run();
    assertThat(reporter.hasError).isFalse();
  }

  @DataProvider(name = "getReporterInstances")
  public Object[][] getReporterInstances(Method method) {
    if (method.getName().toLowerCase(Locale.ROOT).contains("jvmarguments")) {
      return new Object[][] {{new EmailableReporter2(), "emailable.report2.name"}};
    }
    return new Object[][] {{new EmailableReporter2()}};
  }

  private void runTestViaRunMethod(IReporter reporter, String jvm) {
    String name = Long.toString(System.currentTimeMillis());
    File output = createDirInTempDir(name);
    String filename = "report" + name + ".html";
    if (jvm != null) {
      System.setProperty(jvm, filename);
    }
    try {
      TestNG testNG = create();
      testNG.setOutputDirectory(output.getAbsolutePath());
      if (reporter instanceof EmailableReporter2) {
        ((EmailableReporter2) reporter).setFileName(filename);
      }
      testNG.addListener((ITestNGListener) reporter);
      testNG.setTestClasses(new Class[] {ReporterSample.class});
      testNG.run();
    } finally {
      if (jvm != null) {
        // reset the jvm argument if it was set
        System.setProperty(jvm, "");
      }
    }

    File actual = new File(output.getAbsolutePath(), filename);
    assertThat(actual).exists();
  }
}
