package org.testng.reporters;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;
import org.testng.ITestNGListener;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.reporters.samples.issue1830.BarSample;
import org.testng.reporters.samples.issue1830.BaseSample;
import org.testng.reporters.samples.issue1830.ChildSample;
import org.testng.reporters.samples.issue1830.DisabledSetUpSample;
import org.testng.reporters.samples.issue1830.FooSample;
import org.testng.reporters.samples.issue1830.InheritingSample;
import org.testng.reporters.samples.issue1830.WindowsOnlySample;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlInclude;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import test.SimpleBaseTest;
import test.TestHelper;

/**
 * A test method that the run leaves out does not run. The JUnit reports list it as they list a
 * disabled test method.
 */
public class JUnitReportExcludedMethodsTest extends SimpleBaseTest {

  private static final String SUITE = "suite";
  private static final String TEST = "test";
  private static final String FOO = FooSample.class.getName();
  private static final String BAR = BarSample.class.getName();

  /** Each way to leave out {@code FooSample.a}. {@code FooSample.c} is disabled in all of them. */
  enum LeaveOutA {
    EXCLUDED_GROUP {
      @Override
      void apply(XmlTest test) {
        test.addExcludedGroup("windows");
      }
    },
    EXCLUDE_TAG {
      @Override
      void apply(XmlTest test) {
        foo(test).getExcludedMethods().add("a");
      }
    },
    INCLUDE_TAG_FOR_B {
      @Override
      void apply(XmlTest test) {
        foo(test).getIncludedMethods().add(new XmlInclude("b"));
      }
    };

    abstract void apply(XmlTest test);

    private static XmlClass foo(XmlTest test) {
      return test.getXmlClasses().get(0);
    }
  }

  @DataProvider(name = "waysToLeaveOutA")
  public Object[][] waysToLeaveOutA() {
    return new Object[][] {
      {LeaveOutA.EXCLUDED_GROUP}, {LeaveOutA.EXCLUDE_TAG}, {LeaveOutA.INCLUDE_TAG_FOR_B}
    };
  }

  @Test(description = "GITHUB-1830", dataProvider = "waysToLeaveOutA")
  public void junitReportReporterListsALeftOutTestMethodAsSkipped(LeaveOutA leaveOutA)
      throws Exception {
    Path outputDir = run(leaveOutA, new JUnitReportReporter());

    Element foo = parse(outputDir.resolve("junitreports").resolve("TEST-" + FOO + ".xml"));
    assertThat(attributes(foo, "tests", "skipped", "failures", "errors"))
        .isEqualTo("tests=3 skipped=2 failures=0 errors=0");
    assertThat(testCases(foo))
        .containsExactlyInAnyOrder(FOO + "#a skipped", FOO + "#b", FOO + "#c skipped");

    Element bar = parse(outputDir.resolve("junitreports").resolve("TEST-" + BAR + ".xml"));
    assertThat(attributes(bar, "tests", "skipped", "failures", "errors"))
        .isEqualTo("tests=1 skipped=0 failures=0 errors=0");
    assertThat(testCases(bar)).containsExactly(BAR + "#a");
  }

  @Test(description = "GITHUB-1830", dataProvider = "waysToLeaveOutA")
  public void junitXmlReporterListsALeftOutTestMethodAsIgnored(LeaveOutA leaveOutA)
      throws Exception {
    Path outputDir = run(leaveOutA, new JUnitXMLReporter());

    Element test = parse(outputDir.resolve(SUITE).resolve(TEST + ".xml"));
    assertThat(attributes(test, "tests", "ignored", "failures", "errors"))
        .isEqualTo("tests=2 ignored=2 failures=0 errors=0");
    assertThat(testCases(test))
        .containsExactlyInAnyOrder(FOO + "#a ignored", FOO + "#b", FOO + "#c ignored", BAR + "#a");
  }

  @Test(description = "GITHUB-1830")
  public void junitReportReporterListsALeftOutInheritedMethodUnderTheClassThatRunsIt()
      throws Exception {
    Path outputDir = runInheritedWithoutTheWindowsGroup(new JUnitReportReporter());

    String base = BaseSample.class.getName();
    String child = ChildSample.class.getName();
    Element baseReport = parse(outputDir.resolve("junitreports").resolve("TEST-" + base + ".xml"));
    assertThat(attributes(baseReport, "tests", "skipped", "failures", "errors"))
        .isEqualTo("tests=3 skipped=2 failures=0 errors=0");
    assertThat(testCases(baseReport))
        .containsExactlyInAnyOrder(base + "#a skipped", base + "#b", base + "#c skipped");
    Element childReport =
        parse(outputDir.resolve("junitreports").resolve("TEST-" + child + ".xml"));
    assertThat(attributes(childReport, "tests", "skipped", "failures", "errors"))
        .isEqualTo("tests=3 skipped=2 failures=0 errors=0");
    assertThat(testCases(childReport))
        .containsExactlyInAnyOrder(child + "#a skipped", child + "#b", child + "#c skipped");
  }

  @Test(description = "GITHUB-1830")
  public void junitXmlReporterListsALeftOutInheritedMethodOncePerClassThatRunsIt()
      throws Exception {
    Path outputDir = runInheritedWithoutTheWindowsGroup(new JUnitXMLReporter());

    // This reporter names the declaring class in every test case, the ones that ran included.
    String base = BaseSample.class.getName();
    Element test = parse(outputDir.resolve(SUITE).resolve(TEST + ".xml"));
    assertThat(attributes(test, "tests", "ignored", "failures", "errors"))
        .isEqualTo("tests=2 ignored=4 failures=0 errors=0");
    assertThat(testCases(test))
        .containsExactlyInAnyOrder(
            base + "#a ignored",
            base + "#a ignored",
            base + "#b",
            base + "#b",
            base + "#c ignored",
            base + "#c ignored");
  }

  @Test(description = "GITHUB-1830")
  public void junitReportReporterWritesAReportForAClassWhoseTestMethodsAreAllLeftOut()
      throws Exception {
    Path outputDir = runWindowsOnlyWithoutTheWindowsGroup(new JUnitReportReporter());

    String windowsOnly = WindowsOnlySample.class.getName();
    Path report = outputDir.resolve("junitreports").resolve("TEST-" + windowsOnly + ".xml");
    assertThat(report).exists();
    Element windowsOnlyReport = parse(report);
    assertThat(attributes(windowsOnlyReport, "tests", "skipped", "failures", "errors"))
        .isEqualTo("tests=2 skipped=2 failures=0 errors=0");
    assertThat(testCases(windowsOnlyReport))
        .containsExactlyInAnyOrder(windowsOnly + "#a skipped", windowsOnly + "#c skipped");

    Element bar = parse(outputDir.resolve("junitreports").resolve("TEST-" + BAR + ".xml"));
    assertThat(attributes(bar, "tests", "skipped", "failures", "errors"))
        .isEqualTo("tests=1 skipped=0 failures=0 errors=0");
    assertThat(testCases(bar)).containsExactly(BAR + "#a");
  }

  @Test(description = "GITHUB-1830")
  public void junitXmlReporterListsTheTestMethodsOfAClassThatAreAllLeftOut() throws Exception {
    Path outputDir = runWindowsOnlyWithoutTheWindowsGroup(new JUnitXMLReporter());

    String windowsOnly = WindowsOnlySample.class.getName();
    Element test = parse(outputDir.resolve(SUITE).resolve(TEST + ".xml"));
    assertThat(attributes(test, "tests", "ignored", "failures", "errors"))
        .isEqualTo("tests=1 ignored=2 failures=0 errors=0");
    assertThat(testCases(test))
        .containsExactlyInAnyOrder(
            windowsOnly + "#a ignored", windowsOnly + "#c ignored", BAR + "#a");
  }

  @Test(description = "GITHUB-1265")
  public void junitReportReporterDoesNotListALeftOutConfigurationMethod() throws Exception {
    // Both classes have the @BeforeSuite method, so the run leaves out the second copy. That copy
    // is a disabled configuration method, not a disabled test method.
    Path outputDir = TestHelper.createRandomDirectory();
    XmlSuite suite = createXmlSuite(SUITE);
    createXmlTest(suite, TEST, DisabledSetUpSample.class, InheritingSample.class);
    TestNG tng = create(outputDir, suite);
    tng.addListener(new JUnitReportReporter());
    tng.run();

    String parent = DisabledSetUpSample.class.getName();
    String child = InheritingSample.class.getName();
    Element parentReport =
        parse(outputDir.resolve("junitreports").resolve("TEST-" + parent + ".xml"));
    assertThat(testCases(parentReport)).containsExactly(parent + "#one");
    Element childReport =
        parse(outputDir.resolve("junitreports").resolve("TEST-" + child + ".xml"));
    assertThat(testCases(childReport)).containsExactlyInAnyOrder(child + "#one", child + "#two");
  }

  @Test(description = "GITHUB-1830", dataProvider = "waysToLeaveOutA")
  public void consoleSummaryCountsALeftOutTestMethodAsIgnored(LeaveOutA leaveOutA)
      throws IOException {
    XmlSuite suite = createXmlSuite(SUITE);
    XmlTest test = createXmlTest(suite, TEST, FooSample.class, BarSample.class);
    leaveOutA.apply(test);
    TestNG tng = create(TestHelper.createRandomDirectory(), suite);
    tng.setVerbose(1);
    String output = ReportedOutput.of(tng, new TestListenerAdapter());
    assertThat(output).contains("Total tests run: 2, Passes: 2, Failures: 0, Skips: 0, Ignored: 2");
  }

  private static Path run(LeaveOutA leaveOutA, ITestNGListener reporter) throws IOException {
    Path outputDir = TestHelper.createRandomDirectory();
    XmlSuite suite = createXmlSuite(SUITE);
    XmlTest test = createXmlTest(suite, TEST, FooSample.class, BarSample.class);
    leaveOutA.apply(test);
    TestNG tng = create(outputDir, suite);
    tng.addListener(reporter);
    tng.run();
    return outputDir;
  }

  private static Path runInheritedWithoutTheWindowsGroup(ITestNGListener reporter)
      throws IOException {
    Path outputDir = TestHelper.createRandomDirectory();
    XmlSuite suite = createXmlSuite(SUITE);
    createXmlTest(suite, TEST, BaseSample.class, ChildSample.class).addExcludedGroup("windows");
    TestNG tng = create(outputDir, suite);
    tng.addListener(reporter);
    tng.run();
    return outputDir;
  }

  private static Path runWindowsOnlyWithoutTheWindowsGroup(ITestNGListener reporter)
      throws IOException {
    Path outputDir = TestHelper.createRandomDirectory();
    XmlSuite suite = createXmlSuite(SUITE);
    createXmlTest(suite, TEST, WindowsOnlySample.class, BarSample.class)
        .addExcludedGroup("windows");
    TestNG tng = create(outputDir, suite);
    tng.addListener(reporter);
    tng.run();
    return outputDir;
  }

  private static Element parse(Path report) throws Exception {
    return DocumentBuilderFactory.newInstance()
        .newDocumentBuilder()
        .parse(report.toFile())
        .getDocumentElement();
  }

  private static String attributes(Element element, String... names) {
    List<String> values = new ArrayList<>();
    for (String name : names) {
      values.add(name + "=" + element.getAttribute(name));
    }
    return String.join(" ", values);
  }

  /** Each test case as its class name, its name and the name of its first child element. */
  private static List<String> testCases(Element suite) {
    List<String> testCases = new ArrayList<>();
    NodeList elements = suite.getElementsByTagName(XMLConstants.TESTCASE);
    for (int i = 0; i < elements.getLength(); i++) {
      Element testCase = (Element) elements.item(i);
      StringBuilder description =
          new StringBuilder(testCase.getAttribute(XMLConstants.ATTR_CLASSNAME))
              .append('#')
              .append(testCase.getAttribute(XMLConstants.ATTR_NAME));
      for (Node child = testCase.getFirstChild(); child != null; child = child.getNextSibling()) {
        if (child.getNodeType() == Node.ELEMENT_NODE) {
          description.append(' ').append(child.getNodeName());
          break;
        }
      }
      testCases.add(description.toString());
    }
    return testCases;
  }
}
