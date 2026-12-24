package test.reports;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.Locale;
import org.testng.IReporter;
import org.testng.ITestNGListener;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.reporters.EmailableReporter2;
import test.SimpleBaseTest;
import test.name.BlankNameSample;
import test.name.ITestSample;
import test.reports.issue3038.AnotherTestCaseSample;
import test.reports.issue3038.ExceptionAwareEmailableReporter;
import test.reports.issue3038.TestCaseSample;
import test.reports.issue3038.TestCaseWithConfigProblemSample;
import test.reports.issue3418.FactoryOnlySample;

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

  @Test(description = "Half of a surrogate pair made the report lose the text around it")
  public void aNameWithHalfOfASurrogatePairDoesNotCutTheReport() throws IOException {
    File output = createDirInTempDir("emailable-surrogate");
    EmailableReporter2 reporter = new EmailableReporter2();
    TestNG testng = create(createXmlSuite("Suite", "Half \ud83d", ITestSample.class));
    testng.setOutputDirectory(output.getAbsolutePath());
    testng.addListener(reporter);
    testng.run();

    assertThat(Files.readString(output.toPath().resolve(reporter.getFileName())))
        .contains("Half ?", "ITestSample#run (test1)")
        .endsWith("</html>" + System.lineSeparator());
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
