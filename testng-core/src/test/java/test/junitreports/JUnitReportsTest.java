package test.junitreports;

import static javax.xml.XMLConstants.W3C_XML_SCHEMA_NS_URI;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;
import static test.junitreports.TestClassContainerForGithubIssue1265.FirstTest;
import static test.junitreports.TestClassContainerForGithubIssue1265.SecondTest;
import static test.junitreports.TestClassContainerForGithubIssue1265.ThirdTest;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathFactory;
import org.testng.ITestNGListener;
import org.testng.ITestResult;
import org.testng.Reporter;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.reporters.XMLConstants;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;
import test.InvokedMethodNameListener;
import test.SimpleBaseTest;
import test.TestHelper;
import test.junitreports.issue2124.TestClassSample;
import test.junitreports.issue421.ConfigurationOrderSample;
import test.junitreports.issue421.DataProviderRowsSample;
import test.junitreports.issue421.ParallelRunSample;
import test.junitreports.issue421.RunOrderSample;
import test.junitreports.issue421.SameStartTimeListener;
import test.junitreports.issue993.SampleTestClass;

public class JUnitReportsTest extends SimpleBaseTest {

  private static final String TESTS = "tests";
  private static final String ERRORS = "errors";
  private static final String FAILURES = "failures";
  private static final String IGNORED = "ignored";
  private static final String SKIPPED = "skipped";
  private static final String JUNIT_XSD = "jenkins-junit.xsd";
  private static String clazz = SimpleTestSample.class.getName();
  private static List<Testcase> testcaseList =
      Arrays.asList(
          Testcase.newInstance("childTest", clazz, SKIPPED),
          Testcase.newInstance("masterTest", clazz, "error"),
          Testcase.newInstance("masterTest", clazz, "failure"),
          Testcase.newInstance("iShouldNeverBeExecuted", clazz, SKIPPED),
          Testcase.newInstance("iShouldNeverBeExecuted", clazz, IGNORED));

  @Test
  public void testJUnitXMLReporter() throws IOException {
    runTest(2, 0, 1, 1, 0, new LocalJUnitXMLReporter(), false);
  }

  @Test
  public void testJUnitReportReporter() throws IOException {
    runTest(3, 1, 0, 0, 2, new LocalJUnitReportReporter(), true);
  }

  @Test
  public void testJUnitReportReporterWithMultipleClasses() throws IOException {
    Path outputDir = TestHelper.createRandomDirectory();
    Class<?>[] classes = new Class<?>[] {FirstTest.class, SecondTest.class, ThirdTest.class};
    Map<Class<?>, Map<String, Integer>> mapping = new HashMap<>();
    mapping.put(FirstTest.class, createMapFor(2, 1));
    mapping.put(SecondTest.class, createMapFor(1, 0));
    mapping.put(ThirdTest.class, createMapFor(1, 0));

    TestNG tng = createTests(outputDir, "suite", classes);
    LocalJUnitReportReporter reportReporter = new LocalJUnitReportReporter();
    tng.addListener(reportReporter);
    tng.run();
    for (Class<?> clazz : classes) {
      Testsuite suite = reportReporter.getTestsuite(clazz.getName());
      Map<String, Integer> attributes = mapping.get(clazz);
      assertThat(suite.getName())
          .withFailMessage("Suite Name validation.")
          .isEqualTo(clazz.getName());
      assertThat(suite.getTests())
          .withFailMessage("<test> count validation.")
          .isEqualTo(attributes.get(TESTS).intValue());
      assertThat(suite.getErrors())
          .withFailMessage("errored count validation.")
          .isEqualTo(attributes.get(ERRORS).intValue());
      assertThat(suite.getIgnored())
          .withFailMessage("ignored count validation.")
          .isEqualTo(attributes.get(IGNORED).intValue());
      assertThat(suite.getFailures())
          .withFailMessage("failure count validation.")
          .isEqualTo(attributes.get(FAILURES).intValue());
      assertThat(suite.getSkipped())
          .withFailMessage("skipped count validation.")
          .isEqualTo(attributes.get(SKIPPED).intValue());
    }
  }

  @Test
  public void testTestCaseOrderingInJUnitReportReporterWhenPrioritiesDefined() throws IOException {
    Path outputDir = TestHelper.createRandomDirectory();
    TestNG tng = createTests(outputDir, "suite", Issue1262TestSample.class);
    LocalJUnitReportReporter reportReporter = new LocalJUnitReportReporter();
    tng.addListener(reportReporter);
    tng.run();
    Testsuite suite = reportReporter.getTestsuite(Issue1262TestSample.class.getName());
    List<String> expected =
        List.of("testRoles001_Post", "testRoles002_Post", "testRoles003_Post", "testRoles004_Post");
    List<String> actual = new ArrayList<>();
    for (Testcase testcase : suite.getTestcase()) {
      actual.add(testcase.getName().trim());
    }
    assertThat(actual).isEqualTo(expected);
  }

  @Test(description = "GITHUB-421")
  public void testCasesFollowTheRunOrderWhenPrioritiesAreEqual() throws IOException {
    Path outputDir = TestHelper.createRandomDirectory();
    TestNG tng = createTests(outputDir, "suite", RunOrderSample.class);
    InvokedMethodNameListener listener = new InvokedMethodNameListener();
    LocalJUnitReportReporter reportReporter = new LocalJUnitReportReporter();
    tng.addListener(listener);
    tng.addListener(reportReporter);
    tng.run();
    // The dependencies of the sample set this run order. It is not the order of the names.
    assertThat(listener.getInvokedMethodNames())
        .containsExactly("golf", "charlie", "hotel", "alpha", "foxtrot", "bravo", "echo", "delta");
    Testsuite suite = reportReporter.getTestsuite(RunOrderSample.class.getName());
    assertThat(testCaseNames(suite)).isEqualTo(listener.getInvokedMethodNames());
  }

  @Test(description = "GITHUB-421")
  public void testCasesFollowTheStartTimesInAParallelRun() throws IOException {
    Path outputDir = TestHelper.createRandomDirectory();
    XmlSuite xmlSuite = createXmlSuite("suite");
    xmlSuite.setParallel(XmlSuite.ParallelMode.METHODS);
    xmlSuite.setThreadCount(2);
    createXmlTest(xmlSuite, "test", ParallelRunSample.class);
    TestNG tng = create(outputDir, xmlSuite);
    InvokedMethodNameListener listener = new InvokedMethodNameListener();
    LocalJUnitReportReporter reportReporter = new LocalJUnitReportReporter();
    tng.addListener(listener);
    tng.addListener(reportReporter);
    tng.run();
    Testsuite suite = reportReporter.getTestsuite(ParallelRunSample.class.getName());
    List<String> names = testCaseNames(suite);
    assertThat(names)
        .containsExactlyInAnyOrder("one", "two", "three", "four", "five", "six", "seven", "eight");
    // Two methods run at the same time, so the run order changes from one run to the next. The
    // report follows the start times, and two methods can share one.
    List<Long> startTimes = new ArrayList<>();
    for (String name : names) {
      startTimes.add(listener.getResult(name).getStartMillis());
    }
    assertThat(startTimes).withFailMessage("%s started at %s", names, startTimes).isSorted();
  }

  @Test(description = "GITHUB-421")
  public void testCasesThatStartInTheSameMillisecondFollowTheRunOrder() throws IOException {
    Path outputDir = TestHelper.createRandomDirectory();
    TestNG tng = createTests(outputDir, "suite", RunOrderSample.class);
    InvokedMethodNameListener listener = new InvokedMethodNameListener();
    LocalJUnitReportReporter reportReporter = new LocalJUnitReportReporter();
    tng.addListener(listener);
    tng.addListener(new SameStartTimeListener());
    tng.addListener(reportReporter);
    tng.run();
    assertThat(listener.getInvokedMethodNames())
        .containsExactly("golf", "charlie", "hotel", "alpha", "foxtrot", "bravo", "echo", "delta");
    Testsuite suite = reportReporter.getTestsuite(RunOrderSample.class.getName());
    assertThat(testCaseNames(suite)).isEqualTo(listener.getInvokedMethodNames());
  }

  @Test(description = "GITHUB-421")
  public void testCasesOfTwoTestTagsThatStartInTheSameMillisecondFollowTheRunOrder()
      throws IOException {
    Path outputDir = TestHelper.createRandomDirectory();
    // Both <test> tags run the same class, so the report of the class holds the results of both.
    XmlSuite xmlSuite = createXmlSuite("suite");
    createXmlTest(xmlSuite, "first", RunOrderSample.class);
    createXmlTest(xmlSuite, "second", RunOrderSample.class);
    TestNG tng = create(outputDir, xmlSuite);
    // The report names a test case after its method, so add the <test> tag to tell them apart.
    LocalJUnitReportReporter reportReporter =
        new LocalJUnitReportReporter() {
          @Override
          protected String getTestName(ITestResult tr) {
            return tr.getTestContext().getName() + "." + tr.getMethod().getMethodName();
          }
        };
    InvokedMethodNameListener listener = new InvokedMethodNameListener();
    tng.addListener(listener);
    tng.addListener(new SameStartTimeListener());
    tng.addListener(reportReporter);
    tng.run();
    List<String> invoked = new ArrayList<>();
    List<String> expected = new ArrayList<>();
    for (String test : List.of("first", "second")) {
      for (String method :
          List.of("golf", "charlie", "hotel", "alpha", "foxtrot", "bravo", "echo", "delta")) {
        invoked.add(method);
        expected.add(test + "." + method);
      }
    }
    assertThat(listener.getInvokedMethodNames()).isEqualTo(invoked);
    Testsuite suite = reportReporter.getTestsuite(RunOrderSample.class.getName());
    assertThat(testCaseNames(suite)).isEqualTo(expected);
  }

  @Test(description = "GITHUB-421")
  public void failedConfigurationsThatStartInTheSameMillisecondFollowTheRunOrder()
      throws IOException {
    Path outputDir = TestHelper.createRandomDirectory();
    TestNG tng = createTests(outputDir, "suite", ConfigurationOrderSample.class);
    InvokedMethodNameListener listener = new InvokedMethodNameListener();
    LocalJUnitReportReporter reportReporter = new LocalJUnitReportReporter();
    tng.addListener(listener);
    tng.addListener(new SameStartTimeListener());
    tng.addListener(reportReporter);
    tng.run();
    assertThat(listener.getInvokedMethodNames())
        .containsExactly("openResources", "test", "closeDatabase", "closeFiles", "closeServer");
    assertThat(listener.getSkippedMethodNames()).containsExactly("test");
    Testsuite suite = reportReporter.getTestsuite(ConfigurationOrderSample.class.getName());
    assertThat(testCaseNames(suite)).isEqualTo(listener.getInvokedMethodNames());
    assertThat(suite.getErrors()).isEqualTo(4);
    assertThat(suite.getSkipped()).isEqualTo(1);
  }

  @Test(description = "GITHUB-421")
  public void dataProviderRowsThatStartInTheSameMillisecondFollowTheirOrder() throws IOException {
    Path outputDir = TestHelper.createRandomDirectory();
    TestNG tng = createTests(outputDir, "suite", DataProviderRowsSample.class);
    // The report names a test case after its method, so add the row to tell the rows apart.
    LocalJUnitReportReporter reportReporter =
        new LocalJUnitReportReporter() {
          @Override
          protected String getTestName(ITestResult tr) {
            return tr.getMethod().getMethodName() + Arrays.toString(tr.getParameters());
          }
        };
    tng.addListener(new SameStartTimeListener());
    tng.addListener(reportReporter);
    tng.run();
    Testsuite suite = reportReporter.getTestsuite(DataProviderRowsSample.class.getName());
    assertThat(testCaseNames(suite))
        .containsExactly(
            "row[one]",
            "row[two]",
            "row[three]",
            "row[four]",
            "row[five]",
            "row[six]",
            "row[seven]",
            "row[eight]");
  }

  private static List<String> testCaseNames(Testsuite suite) {
    List<String> names = new ArrayList<>();
    for (Testcase testcase : suite.getTestcase()) {
      names.add(testcase.getName().trim());
    }
    return names;
  }

  @Test
  public void testEnsureTestnameDoesnotAcceptNullValues() throws IOException {
    Path outputDir = TestHelper.createRandomDirectory();
    TestNG tng = createTests(outputDir, "suite", SampleTestClass.class);
    LocalJUnitReportReporter reportReporter = new LocalJUnitReportReporter();
    tng.addListener(reportReporter);
    tng.run();
    Testsuite suite = reportReporter.getTestsuite(SampleTestClass.class.getName());
    Testcase testcase = suite.getTestcase().get(0);
    String actual = testcase.getName();
    assertThat(actual).isEqualTo("Test_001");
  }

  @Test
  public void ensureTestReportContainsValidSysOutContent() throws Exception {
    Class<?> testClass = TestClassSample.class;
    Path outputDir = TestHelper.createRandomDirectory();
    TestNG tng = createTests(outputDir, "suite", testClass);
    tng.setUseDefaultListeners(true);
    Reporter.clear();
    tng.run();
    Document doc = getJunitReport(outputDir, testClass);
    XPath xPath = XPathFactory.newInstance().newXPath();

    // Define a result for each test case in the test class that can be used to compare the expected
    // and actual results.
    class TestCaseResult {
      private final String name;
      private final String failureMessage;
      private final String systemOut;

      // Construct an expected result.
      public TestCaseResult(String name, String failureMessage, String... systemOut) {
        this.name = name;
        this.failureMessage = failureMessage;
        this.systemOut = systemOut.length > 0 ? String.join("\n", systemOut) : null;
      }

      // Construct from an actual testcase xml report element.
      public TestCaseResult(Element actualTestCaseElement) {
        name = actualTestCaseElement.getAttribute(XMLConstants.ATTR_NAME);

        NodeList failureList = actualTestCaseElement.getElementsByTagName(XMLConstants.FAILURE);
        NodeList systemOutList =
            actualTestCaseElement.getElementsByTagName(XMLConstants.SYSTEM_OUT);
        assertThat(failureList.getLength()).isLessThanOrEqualTo(1);
        assertThat(systemOutList.getLength()).isLessThanOrEqualTo(1);

        failureMessage =
            1 == failureList.getLength()
                ? ((Element) failureList.item(0)).getAttribute(XMLConstants.ATTR_MESSAGE)
                : null;
        systemOut =
            1 == systemOutList.getLength() ? systemOutList.item(0).getTextContent().trim() : null;
      }

      public boolean matches(TestCaseResult testCaseResult) {
        return toString().equals(testCaseResult.toString());
      }

      @Override
      public String toString() {
        return String.format(
            "TestCaseResult{name='%s', failureMessage='%s', systemOut='%s'}",
            name, failureMessage, systemOut);
      }
    }

    // Build a list of expected test case results and describe their possible failure or system-out
    // values.
    List<TestCaseResult> expectedTestCaseResults =
        Arrays.asList(
            // Verify the system-out for the reporter testcase.
            new TestCaseResult(
                TestClassSample.TEST_METHOD_WITH_REPORTER,
                null,
                TestClassSample.MESSAGE_1,
                TestClassSample.MESSAGE_2),
            // Verify the system-out for multiple test cases of the same name from the data provider
            // testcase.
            new TestCaseResult(
                TestClassSample.TEST_METHOD_WITH_DATA_PROVIDER_REPORTER,
                null,
                TestClassSample.MESSAGE_3),
            // Verify the system-out for multiple test cases of the same name from the data provider
            // testcase.
            new TestCaseResult(
                TestClassSample.TEST_METHOD_WITH_DATA_PROVIDER_REPORTER,
                null,
                TestClassSample.MESSAGE_4),
            // Verify that a test case can include system-out and failure elements.
            new TestCaseResult(
                TestClassSample.TEST_METHOD_FAIL_WITH_REPORTER,
                TestClassSample.MESSAGE_FAIL,
                TestClassSample.MESSAGE_5),
            // Verify that a test case can have a failure element without system-out.
            new TestCaseResult(
                TestClassSample.TEST_METHOD_FAIL_NO_REPORTER, TestClassSample.MESSAGE_FAIL),
            // Verify that a test case without any Reporter logs does not include a system-out
            // element.
            new TestCaseResult(TestClassSample.TEST_METHOD_NO_REPORTER, null));

    // Verify that the count of actual xml testcase elements matches the count of expected test case
    // results.
    NodeList actualTestcases = doc.getElementsByTagName(XMLConstants.TESTCASE);
    assertThat(actualTestcases.getLength()).isEqualTo(expectedTestCaseResults.size());
    // Verify that each actual xml testcase element matches exactly one expected test case result.
    for (int i = 0; i < actualTestcases.getLength(); i++) {
      Element actualTestCaseElement = (Element) actualTestcases.item(i);
      TestCaseResult actualTestCaseResult = new TestCaseResult(actualTestCaseElement);
      long actualMatchCount =
          expectedTestCaseResults.stream()
              .filter(
                  expectedTestCaseResult -> expectedTestCaseResult.matches(actualTestCaseResult))
              .count();
      assertThat(actualMatchCount)
          .withFailMessage(
              String.format(
                  "Could not find an expected result for actual test case result %s",
                  actualTestCaseResult))
          .isEqualTo(1);
    }

    // Verify the actual full system-out for the testsuite which includes output lines from
    // before, after, and test case methods.
    String actualFullOutputExpression = "//testsuite/system-out";
    String actualFullOutputData =
        ((String) xPath.compile(actualFullOutputExpression).evaluate(doc, XPathConstants.STRING))
            .trim();
    List<String> actualFullOutputList = Arrays.asList(actualFullOutputData.split("\n"));

    String[] expectedTestCaseOutputList =
        expectedTestCaseResults.stream()
            .flatMap(
                result ->
                    null == result.systemOut
                        ? Stream.empty()
                        : Arrays.stream(result.systemOut.split("\n")))
            .toArray(String[]::new);
    int expectedFullOutputCount = expectedTestCaseOutputList.length + 2;

    // Verify that the count of actual xml testsuite system-out lines matches the count of expected
    // output lines.
    assertThat(actualFullOutputList.size()).isEqualTo(expectedFullOutputCount);

    // Verify that before and after messages are at the beginning and end of the testsuite
    // system-out.
    assertThat(actualFullOutputList.get(0)).isEqualTo(TestClassSample.MESSAGE_BEFORE);
    assertThat(actualFullOutputList.get(expectedFullOutputCount - 1))
        .isEqualTo(TestClassSample.MESSAGE_AFTER);

    // The order of messages from the test cases depends on the order the test cases were run so
    // allow the check to be in any order.
    assertThat(actualFullOutputList.subList(1, expectedFullOutputCount - 1))
        .containsExactlyInAnyOrder(expectedTestCaseOutputList);
  }

  // Test that a class that does not have any Reporter output does not add any system-out elements.
  @Test
  public void ensureTestReportContainsNoSysOutContent() throws Exception {
    Class<?> testClass = SimpleTestSample.class;
    Path outputDir = TestHelper.createRandomDirectory();
    TestNG tng = createTests(outputDir, "suite", testClass);
    tng.setUseDefaultListeners(true);
    Reporter.clear();
    tng.run();
    Document doc = getJunitReport(outputDir, testClass);
    assertThat(doc.getElementsByTagName("system-out").getLength()).isEqualTo(0);
  }

  private Document getJunitReport(Path outputDir, Class<?> testClass)
      throws IOException, ParserConfigurationException, SAXException {
    DocumentBuilder builder = getJUnitDocumentBuilder();
    String name = "TEST-" + testClass.getName();
    File file =
        new File(
            outputDir.toFile().getAbsolutePath()
                + File.separator
                + "junitreports"
                + File.separator
                + name
                + ".xml");
    return builder.parse(file);
  }

  private DocumentBuilder getJUnitDocumentBuilder()
      throws SAXException, ParserConfigurationException {
    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
    SchemaFactory xsdFactory = SchemaFactory.newInstance(W3C_XML_SCHEMA_NS_URI);
    Schema schema = xsdFactory.newSchema(new File(getPathToResource(JUNIT_XSD)));
    factory.setSchema(schema);
    DocumentBuilder builder = factory.newDocumentBuilder();
    builder.setErrorHandler(
        new DefaultHandler() {
          @Override
          public void error(SAXParseException e) {
            fail("Test Report Parse Error", e);
          }
        });
    return builder;
  }

  private static Map<String, Integer> createMapFor(int testCount, int skipped) {
    Map<String, Integer> map = new HashMap<>();
    map.put(TESTS, testCount);
    map.put(ERRORS, 0);
    map.put(IGNORED, 0);
    map.put(FAILURES, 0);
    map.put(SKIPPED, skipped);
    return map;
  }

  private void runTest(
      int tests,
      int errors,
      int ignored,
      int failures,
      int skipped,
      ITestNGListener reporter,
      boolean useClazzAsSuiteName)
      throws IOException {
    Path outputDir = TestHelper.createRandomDirectory();
    XmlSuite xmlSuite = createXmlSuite("suite");
    XmlTest xmlTest = createXmlTest(xmlSuite, "test");
    createXmlClass(xmlTest, SimpleTestSample.class);
    TestNG tng = create(outputDir, xmlSuite);
    TestsuiteRetriever reportReporter = (TestsuiteRetriever) reporter;
    tng.addListener(reporter);
    tng.run();
    String suitename = SimpleTestSample.class.getName();
    if (!useClazzAsSuiteName) {
      suitename = xmlTest.getName();
    }
    Testsuite suite = reportReporter.getTestsuite(suitename);
    assertThat(suite.getName()).withFailMessage("Suite Name validation.").isEqualTo(suitename);
    assertThat(suite.getTests()).withFailMessage("<test> count validation.").isEqualTo(tests);
    assertThat(suite.getErrors()).withFailMessage("errored count validation.").isEqualTo(errors);
    assertThat(suite.getIgnored()).withFailMessage("ignored count validation.").isEqualTo(ignored);
    assertThat(suite.getFailures())
        .withFailMessage("failure count validation.")
        .isEqualTo(failures);
    assertThat(suite.getSkipped()).withFailMessage("skipped count validation.").isEqualTo(skipped);
    assertThat(suite.getTestcase().size())
        .withFailMessage("test case count validation.")
        .isEqualTo(3);
    List<Testcase> actualTestcases = suite.getTestcase();
    for (Testcase actualTestcase : actualTestcases) {
      assertThat(testcaseList.contains(actualTestcase))
          .withFailMessage("Validation of " + actualTestcase.getName() + " " + "presence.")
          .isTrue();
    }
  }
}
