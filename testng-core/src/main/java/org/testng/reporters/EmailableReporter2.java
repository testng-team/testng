package org.testng.reporters;

import static java.nio.file.Files.newBufferedWriter;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.testng.IReporter;
import org.testng.ISuite;
import org.testng.ISuiteResult;
import org.testng.ITestContext;
import org.testng.ITestResult;
import org.testng.Reporter;
import org.testng.annotations.CustomAttribute;
import org.testng.internal.Utils;
import org.testng.internal.reporters.ParameterSnapshotReader;
import org.testng.internal.reporters.ParameterSnapshots;
import org.testng.log4testng.Logger;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlSuite.ParallelMode;

/**
 * Writes a report of the test results on one HTML page. The default file name is {@code
 * emailable-report.html}.
 *
 * <p>This class implements {@link ParameterSnapshotReader}, so the run asks TestNG to store and
 * keep the parameter snapshots for it. TestNG writes this page after all the invocations of the run
 * end. Without the snapshots, the page can show a parameter as the test left it. For example, a
 * data provider can give the same changeable row to each invocation, or a test can change a value
 * that it gets. See {@link ParameterSnapshotReader}.
 */
public class EmailableReporter2 implements IReporter, ParameterSnapshotReader {
  private static final Logger LOG = Logger.getLogger(EmailableReporter2.class);

  /** The writer of the report file. It is {@code null} until {@link #generateReport} opens it. */
  protected @Nullable PrintWriter writer;

  /** The results that {@link #generateReport} collects, one for each suite. */
  protected final List<SuiteResult> suiteResults = new ArrayList<>();

  // A buffer that the methods reuse.
  private final StringBuilder buffer = new StringBuilder();

  private String fileName = "emailable-report.html";

  /**
   * Sets the name of the report file. When the system property {@code emailable.report2.name} is
   * set and not blank, {@link #createWriter} uses its value instead.
   *
   * @param fileName the name of the file.
   */
  public void setFileName(String fileName) {
    this.fileName = fileName;
  }

  /**
   * Returns the name of the report file.
   *
   * @return the name of the file. After {@link #createWriter} runs, it is the value of the system
   *     property {@code emailable.report2.name}, when that property is set and not blank.
   */
  public String getFileName() {
    return fileName;
  }

  @Override
  public void generateReport(
      List<XmlSuite> xmlSuites, List<ISuite> suites, String outputDirectory) {
    try {
      writer = createWriter(outputDirectory);
    } catch (IOException e) {
      LOG.error("Unable to create output file", e);
      return;
    }
    for (ISuite suite : suites) {
      suiteResults.add(new SuiteResult(suite));
    }

    writeDocumentStart();
    writeHead();
    writeBody();
    writeDocumentEnd();

    writer().close();
  }

  private PrintWriter writer() {
    return Objects.requireNonNull(writer, "generateReport() has not opened the writer yet");
  }

  /**
   * Creates the output directory when it does not exist, and opens the report file in it. When the
   * system property {@code emailable.report2.name} is set and not blank, its value becomes the file
   * name.
   *
   * @param outdir the output directory.
   * @return a writer for the report file.
   * @throws IOException when TestNG cannot open the file.
   */
  protected PrintWriter createWriter(String outdir) throws IOException {
    boolean ignored = new File(outdir).mkdirs();
    String jvmArg = RuntimeBehavior.getDefaultEmailableReport2Name();
    if (jvmArg != null && !jvmArg.trim().isEmpty()) {
      fileName = jvmArg;
    }
    return new PrintWriter(newBufferedWriter(new File(outdir, fileName).toPath()));
  }

  /** Writes the document type and the opening {@code <html>} tag. */
  protected void writeDocumentStart() {
    PrintWriter writer = writer();
    writer.println(
        "<!DOCTYPE html PUBLIC \"-//W3C//DTD XHTML 1.1//EN\" \"https://www.w3.org/TR/xhtml11/DTD/xhtml11.dtd\">");
    writer.println("<html xmlns=\"https://www.w3.org/1999/xhtml\">");
  }

  /** Writes the {@code <head>} element, with the title and the style sheet. */
  protected void writeHead() {
    writer().println("<head>");
    writer().println("<meta http-equiv=\"content-type\" content=\"text/html; charset=UTF-8\"/>");
    writer().println("<title>TestNG Report</title>");
    writeStylesheet();
    writer().println("</head>");
  }

  /** Writes the CSS styles of the report. */
  protected void writeStylesheet() {
    PrintWriter writer = writer();
    writer.print("<style type=\"text/css\">");
    writer.print("table {margin-bottom:10px;border-collapse:collapse;empty-cells:show}");
    writer.print("th,td {border:1px solid #009;padding:.25em .5em}");
    writer.print("th {vertical-align:bottom}");
    writer.print("td {vertical-align:top}");
    writer.print("table a {font-weight:bold}");
    writer.print(".stripe td {background-color: #E6EBF9}");
    writer.print(".num {text-align:right}");
    writer.print(".passedodd td {background-color: #3F3}");
    writer.print(".passedeven td {background-color: #0A0}");
    writer.print(".skippedodd td {background-color: #DDD}");
    writer.print(".skippedeven td {background-color: #CCC}");
    writer.print(".failedodd td,.attn {background-color: #F33}");
    writer.print(".failedeven td,.stripe .attn {background-color: #D00}");
    writer.print(".stacktrace {white-space:pre;font-family:monospace}");
    writer.print(".totop {font-size:85%;text-align:center;border-bottom:2px solid #000}");
    writer.print(".invisible {display:none}");
    writer.println("</style>");
  }

  /**
   * Writes the {@code <body>} element. It holds the suite summary, the scenario summary and the
   * details of each scenario.
   */
  protected void writeBody() {
    writer().println("<body>");
    writeSuiteSummary();
    writeScenarioSummary();
    writeScenarioDetails();
    writer().println("</body>");
  }

  /** Writes the closing {@code </html>} tag. */
  protected void writeDocumentEnd() {
    writer().println("</html>");
  }

  /**
   * Writes a table with one row for each test. A row shows the numbers of passed, skipped, retried
   * and failed tests, the time, and the included and excluded groups. When there is more than one
   * test, it adds a row with the totals. The total time is the sum of the times of the tests for a
   * suite that runs its tests sequentially, and the time from the earliest test start to the latest
   * test end for a suite that runs its tests in parallel (GITHUB-3822).
   */
  protected void writeSuiteSummary() {
    NumberFormat integerFormat = NumberFormat.getIntegerInstance();
    NumberFormat decimalFormat = NumberFormat.getNumberInstance();

    int totalPassedTests = 0;
    int totalSkippedTests = 0;
    int totalFailedTests = 0;
    int totalRetriedTests = 0;
    long totalDuration = 0;

    writer().println("<table>");
    writer().print("<tr>");
    writer().print("<th>Test</th>");
    writer().print("<th># Passed</th>");
    writer().print("<th># Skipped</th>");
    writer().print("<th># Retried</th>");
    writer().print("<th># Failed</th>");
    writer().print("<th>Time (ms)</th>");
    writer().print("<th>Included Groups</th>");
    writer().print("<th>Excluded Groups</th>");
    writer().println("</tr>");

    int testIndex = 0;
    for (SuiteResult suiteResult : suiteResults) {
      writer().print("<tr><th colspan=\"8\">");
      writer().print(Utils.escapeHtml(suiteResult.getSuiteName()));
      writer().println("</th></tr>");

      long suiteDuration = 0;
      for (TestResult testResult : suiteResult.getTestResults()) {
        int passedTests = testResult.getPassedTestCount();
        int skippedTests = testResult.getSkippedTestCount();
        int failedTests = testResult.getFailedTestCount();
        int retriedTests = testResult.getRetriedTestCount();
        long duration = testResult.getDuration();

        writer().print("<tr");
        if ((testIndex % 2) == 1) {
          writer().print(" class=\"stripe\"");
        }
        writer().print(">");

        buffer.setLength(0);
        writeTableData(
            buffer
                .append("<a href=\"#t")
                .append(testIndex)
                .append("\">")
                .append(Utils.escapeHtml(testResult.getTestName()))
                .append("</a>")
                .toString());
        writeTableData(integerFormat.format(passedTests), "num");
        writeTableData(integerFormat.format(skippedTests), skippedTests > 0 ? "num attn" : "num");
        writeTableData(integerFormat.format(retriedTests), retriedTests > 0 ? "num attn" : "num");
        writeTableData(integerFormat.format(failedTests), failedTests > 0 ? "num attn" : "num");
        writeTableData(decimalFormat.format(duration), "num");
        writeTableData(testResult.getIncludedGroups());
        writeTableData(testResult.getExcludedGroups());

        writer().println("</tr>");

        totalPassedTests += passedTests;
        totalSkippedTests += skippedTests;
        totalFailedTests += failedTests;
        totalRetriedTests += retriedTests;
        suiteDuration += duration;

        testIndex++;
      }
      boolean testsInParallel = XmlSuite.ParallelMode.TESTS.equals(suiteResult.getParallelMode());
      if (testsInParallel) {
        suiteDuration = suiteResult.getElapsedDuration();
      }
      totalDuration += suiteDuration;
    }

    // Write the totals when there is more than one test.
    if (testIndex > 1) {
      writer().print("<tr>");
      writer().print("<th>Total</th>");
      writeTableHeader(integerFormat.format(totalPassedTests), "num");
      writeTableHeader(
          integerFormat.format(totalSkippedTests), totalSkippedTests > 0 ? "num attn" : "num");
      writeTableHeader(
          integerFormat.format(totalRetriedTests), totalRetriedTests > 0 ? "num attn" : "num");
      writeTableHeader(
          integerFormat.format(totalFailedTests), totalFailedTests > 0 ? "num attn" : "num");
      writeTableHeader(decimalFormat.format(totalDuration), "num");
      writer().print("<th colspan=\"2\"></th>");
      writer().println("</tr>");
    }

    writer().println("</table>");
  }

  /**
   * Writes a table that lists each scenario. A scenario is one test result. Each scenario row links
   * to the details of its scenario. For each test, the table lists the failed configuration
   * methods, the failed tests, the skipped configuration methods, the skipped tests, the retried
   * tests and the passed tests, in that order.
   */
  protected void writeScenarioSummary() {
    PrintWriter writer = writer();
    writer.print("<table id='summary'>");
    writer.print("<thead>");
    writer.print("<tr>");
    writer.print("<th>Class</th>");
    writer.print("<th>Method</th>");
    writer.print("<th>Start</th>");
    writer.print("<th>Time (ms)</th>");
    writer.print("</tr>");
    writer.print("</thead>");

    int testIndex = 0;
    int scenarioIndex = 0;
    for (SuiteResult suiteResult : suiteResults) {
      writer.print("<tbody><tr><th colspan=\"4\">");
      writer.print(Utils.escapeHtml(suiteResult.getSuiteName()));
      writer.print("</th></tr></tbody>");

      for (TestResult testResult : suiteResult.getTestResults()) {
        writer.printf("<tbody id=\"t%d\">", testIndex);

        String testName = Utils.escapeHtml(testResult.getTestName());
        int startIndex = scenarioIndex;

        scenarioIndex +=
            writeScenarioSummary(
                testName + " &#8212; failed (configuration methods)",
                testResult.getFailedConfigurationResults(),
                "failed",
                scenarioIndex);
        scenarioIndex +=
            writeScenarioSummary(
                testName + " &#8212; failed",
                testResult.getFailedTestResults(),
                "failed",
                scenarioIndex);
        scenarioIndex +=
            writeScenarioSummary(
                testName + " &#8212; skipped (configuration methods)",
                testResult.getSkippedConfigurationResults(),
                "skipped",
                scenarioIndex);
        scenarioIndex +=
            writeScenarioSummary(
                testName + " &#8212; skipped",
                testResult.getSkippedTestResults(),
                "skipped",
                scenarioIndex);
        scenarioIndex +=
            writeScenarioSummary(
                testName + " &#8212; retried",
                testResult.getRetriedTestResults(),
                "retried",
                scenarioIndex);
        scenarioIndex +=
            writeScenarioSummary(
                testName + " &#8212; passed",
                testResult.getPassedTestResults(),
                "passed",
                scenarioIndex);

        if (scenarioIndex == startIndex) {
          writer.print("<tr><th colspan=\"4\" class=\"invisible\"/></tr>");
        }

        writer.println("</tbody>");

        testIndex++;
      }
    }

    writer.println("</table>");
  }

  /** Writes the summary rows of one status of one test, and returns the number of scenarios. */
  private int writeScenarioSummary(
      String description,
      List<ClassResult> classResults,
      String cssClassPrefix,
      int startingScenarioIndex) {
    PrintWriter writer = writer();
    int scenarioCount = 0;
    if (!classResults.isEmpty()) {
      writer.print("<tr><th colspan=\"4\">");
      writer.print(description);
      writer.print("</th></tr>");

      int scenarioIndex = startingScenarioIndex;
      int classIndex = 0;
      for (ClassResult classResult : classResults) {
        String cssClass = cssClassPrefix + ((classIndex % 2) == 0 ? "even" : "odd");

        buffer.setLength(0);

        int scenariosPerClass = 0;
        int methodIndex = 0;
        for (MethodResult methodResult : classResult.getMethodResults()) {
          List<ITestResult> results = methodResult.getResults();
          if (results.isEmpty()) {
            throw new IllegalArgumentException("Should have found atleast 1 result");
          }
          int resultsCount = results.size();

          ITestResult firstResult = results.get(0);
          long start = firstResult.getStartMillis();
          long duration = firstResult.getEndMillis() - start;

          // The first method of a class goes on the same row as the class name.
          if (methodIndex > 0) {
            buffer.append("<tr class=\"").append(cssClass).append("\">");
          }

          // Write the start time and the duration with the first scenario of each method.
          buffer
              .append("<td><a href=\"#m")
              .append(scenarioIndex)
              .append("\">")
              .append(Utils.escapeHtml(invocationDisplayName(firstResult)))
              .append("</a></td>")
              .append("<td rowspan=\"")
              .append(resultsCount)
              .append("\">")
              .append(getFormattedStartTime(start))
              .append("</td>")
              .append("<td rowspan=\"")
              .append(resultsCount)
              .append("\">")
              .append(duration)
              .append("</td></tr>");
          scenarioIndex++;

          // Write the other scenarios of the method.
          for (int i = 1; i < resultsCount; i++) {
            buffer
                .append("<tr class=\"")
                .append(cssClass)
                .append("\">")
                .append("<td><a href=\"#m")
                .append(scenarioIndex)
                .append("\">")
                .append(Utils.escapeHtml(invocationDisplayName(results.get(i))))
                .append("</a></td></tr>");
            scenarioIndex++;
          }

          scenariosPerClass += resultsCount;
          methodIndex++;
        }

        // Write the row of the class, and then the rows of its scenarios.
        writer.print("<tr class=\"");
        writer.print(cssClass);
        writer.print("\">");
        writer.print("<td rowspan=\"");
        writer.print(scenariosPerClass);
        writer.print("\">");
        writer.print(Utils.escapeHtml(classResult.getClassName()));
        writer.print("</td>");
        writer.print(buffer);

        classIndex++;
      }
      scenarioCount = scenarioIndex - startingScenarioIndex;
    }
    return scenarioCount;
  }

  /**
   * Formats the start time of a scenario for the summary table. This class returns the number of
   * milliseconds since the epoch. A subclass can override this method.
   *
   * @param startTimeInMillisFromEpoch the start time, in milliseconds since the epoch.
   * @return the text to show.
   */
  protected String getFormattedStartTime(long startTimeInMillisFromEpoch) {
    return String.valueOf(startTimeInMillisFromEpoch);
  }

  /**
   * Returns the name of one invocation in the summary table. It is the Java method name. The custom
   * name from {@code customTestName} follows in brackets, when there is one.
   */
  private static String invocationDisplayName(ITestResult result) {
    String methodName = result.getMethod().getMethodName();
    String customName = customTestName(result);
    if (customName.isEmpty()) {
      return methodName;
    }
    return methodName + " (" + customName + ")";
  }

  /**
   * Returns the heading of one invocation in the scenario details. It is the class name, then
   * {@code #}, then the method name. The custom name from {@code customTestName} follows in
   * brackets, when there is one.
   */
  private static String scenarioHeading(String className, ITestResult result) {
    String methodName = result.getMethod().getMethodName();
    String customName = customTestName(result);
    if (customName.isEmpty()) {
      return className + "#" + methodName;
    }
    return className + "#" + methodName + " (" + customName + ")";
  }

  /**
   * Returns the name from {@link ITestResult#getName()}, to show next to the Java method name. It
   * returns an empty string for a configuration method, for a blank name, and for a name that
   * equals the method name.
   */
  private static String customTestName(ITestResult result) {
    if (!result.getMethod().isTest()) {
      return "";
    }
    String name = result.getName();
    if (name == null || name.trim().isEmpty() || name.equals(result.getMethod().getMethodName())) {
      return "";
    }
    return name;
  }

  /** Writes the details of each scenario, in the same order as the scenario summary. */
  protected void writeScenarioDetails() {
    PrintWriter writer = writer();
    int scenarioIndex = 0;
    for (SuiteResult suiteResult : suiteResults) {
      for (TestResult testResult : suiteResult.getTestResults()) {
        writer.print("<h2>");
        writer.print(Utils.escapeHtml(testResult.getTestName()));
        writer.print("</h2>");

        scenarioIndex +=
            writeScenarioDetails(testResult.getFailedConfigurationResults(), scenarioIndex);
        scenarioIndex += writeScenarioDetails(testResult.getFailedTestResults(), scenarioIndex);
        scenarioIndex +=
            writeScenarioDetails(testResult.getSkippedConfigurationResults(), scenarioIndex);
        scenarioIndex += writeScenarioDetails(testResult.getSkippedTestResults(), scenarioIndex);
        scenarioIndex += writeScenarioDetails(testResult.getRetriedTestResults(), scenarioIndex);
        scenarioIndex += writeScenarioDetails(testResult.getPassedTestResults(), scenarioIndex);
      }
    }
  }

  /** Writes the details of the scenarios in a list of class results, and returns their number. */
  private int writeScenarioDetails(List<ClassResult> classResults, int startingScenarioIndex) {
    int scenarioIndex = startingScenarioIndex;
    for (ClassResult classResult : classResults) {
      String className = classResult.getClassName();
      for (MethodResult methodResult : classResult.getMethodResults()) {
        List<ITestResult> results = methodResult.getResults();
        if (results.isEmpty()) {
          throw new IllegalStateException("There should have been at-least 1 test result");
        }

        for (ITestResult result : results) {
          String label = Utils.escapeHtml(scenarioHeading(className, result));
          writeScenario(scenarioIndex, label, result);
          scenarioIndex++;
        }
      }
    }

    return scenarioIndex - startingScenarioIndex;
  }

  /** Writes the details of one scenario. */
  private void writeScenario(int scenarioIndex, String label, ITestResult result) {
    writer().print("<h3 id=\"m");
    writer().print(scenarioIndex);
    writer().print("\">");
    writer().print(label);
    writer().print("</h3>");

    writer().print("<table class=\"result\">");

    // Write the parameters, if there are any.
    Object[] parameters = result.getParameters();
    // The colspan of the rows below. It is the number of parameters of the result, not their text.
    int parameterCount = parameters == null ? 0 : parameters.length;
    boolean hasRows = dumpFactoryParametersInfo(result.getFactoryParameters());
    hasRows |= dumpInvocationParametersInfo(result);
    dumpAttributesInfo(result.getMethod().getAttributes());

    // Write the Reporter messages, if there are any.
    List<String> reporterMessages = Reporter.getOutput(result);
    if (!reporterMessages.isEmpty()) {
      writer().print("<tr><th");
      if (parameterCount > 1) {
        writer().printf(" colspan=\"%d\"", parameterCount);
      }
      writer().print(">Messages</th></tr>");

      writer().print("<tr><td");
      if (parameterCount > 1) {
        writer().printf(" colspan=\"%d\"", parameterCount);
      }
      writer().print(">");
      writeReporterMessages(reporterMessages);
      writer().print("</td></tr>");
      hasRows = true;
    }

    // Write the exception, if there is one.
    Throwable throwable = result.getThrowable();
    if (throwable != null) {
      writer().print("<tr><th");
      if (parameterCount > 1) {
        writer().printf(" colspan=\"%d\"", parameterCount);
      }
      writer().print(">");
      writer()
          .print(result.getStatus() == ITestResult.SUCCESS ? "Expected Exception" : "Exception");
      writer().print("</th></tr>");

      writer().print("<tr><td");
      if (parameterCount > 1) {
        writer().printf(" colspan=\"%d\"", parameterCount);
      }
      writer().print(">");
      writeStackTrace(throwable);
      writer().print("</td></tr>");
      hasRows = true;
    }

    if (!hasRows) {
      writer().print("<tr><th");
      if (parameterCount > 1) {
        writer().printf(" colspan=\"%d\"", parameterCount);
      }
      writer().print(" class=\"invisible\"/></tr>");
    }

    writer().print("</table>");
    writer().println("<p class=\"totop\"><a href=\"#summary\">back to summary</a></p>");
  }

  /**
   * Writes the values that the {@code @Factory} used to create the instance. They are not
   * parameters of the invocation, and no snapshot holds them. So this method reads them from the
   * result when it writes the report.
   */
  private boolean dumpFactoryParametersInfo(Object[] factoryParameters) {
    if (factoryParameters.length == 0) {
      return false;
    }
    List<String> values = new ArrayList<>(factoryParameters.length);
    for (Object factoryParameter : factoryParameters) {
      // When toString() returns null, Utils.toString(Object) returns null too, and
      // Utils.escapeHtml does not accept null. So String.valueOf writes the word null instead.
      // ParameterSnapshot#plainValues does the same for the parameters of the invocation.
      values.add(String.valueOf(Utils.toString(factoryParameter)));
    }
    return dumpParametersInfo("Factory Parameter", values);
  }

  /**
   * Writes the values from {@link ParameterSnapshots#reportedPlainValuesOf}. When TestNG stored a
   * snapshot, they are the values as they were when the invocation started. See the class javadoc.
   */
  private boolean dumpInvocationParametersInfo(ITestResult result) {
    return dumpParametersInfo("Parameter", ParameterSnapshots.reportedPlainValuesOf(result));
  }

  /**
   * Writes one row of headers and one row of values, and returns {@code true}. When there are no
   * values, it writes nothing and returns {@code false}. {@code writeScenario} uses the result to
   * decide whether the table needs its hidden empty row.
   */
  private boolean dumpParametersInfo(String prefix, List<String> values) {
    PrintWriter writer = writer();
    if (values.isEmpty()) {
      return false;
    }
    writer.print("<tr class=\"param\">");
    for (int i = 1; i <= values.size(); i++) {
      writer.print(String.format("<th>%s #", prefix));
      writer.print(i);
      writer.print("</th>");
    }
    writer.print("</tr><tr class=\"param stripe\">");
    for (String value : values) {
      writer.print("<td>");
      writer.print(Utils.escapeHtml(value));
      writer.print("</td>");
    }
    writer.print("</tr>");
    return true;
  }

  private void dumpAttributesInfo(CustomAttribute[] attributes) {
    PrintWriter writer = writer();
    int parameterCount = attributes == null ? 0 : attributes.length;
    if (parameterCount == 0) {
      return;
    }
    writer.print("<tr class=\"param\">");
    writer.print(String.format("<th colspan=3>%s</th>", "Attribute(s)"));
    writer.print("</tr>");
    writer.print("<tr class=\"param stripe\">");
    writer.print("<th>#</th><th>Name</th><th>Value(s)</th>");
    writer.print("</tr>");
    int i = 1;
    for (CustomAttribute attribute : attributes) {
      writer.print("<tr>");
      writer.print("<td>" + String.format("%02d.", i++) + "</td>");
      writer.print("<td>" + attribute.name() + "</td>");
      writer.print("<td>" + Utils.escapeHtml(Arrays.toString(attribute.values())) + "</td>");
      writer.print("</tr>");
    }
  }

  /**
   * Writes the {@link Reporter} messages of a scenario, with a line break between them. It escapes
   * the HTML in each message when {@link Reporter#getEscapeHtml()} is {@code true}.
   *
   * @param reporterMessages the messages.
   * @throws IllegalStateException when {@code reporterMessages} is empty.
   */
  protected void writeReporterMessages(List<String> reporterMessages) {
    PrintWriter writer = writer();
    writer.print("<div class=\"messages\">");
    Iterator<String> iterator = reporterMessages.iterator();
    if (!iterator.hasNext()) {
      throw new IllegalStateException("There should have been at-least 1 message.");
    }
    if (Reporter.getEscapeHtml()) {
      writer.print(Utils.escapeHtml(iterator.next()));
    } else {
      writer.print(iterator.next());
    }
    while (iterator.hasNext()) {
      writer.print("<br/>");
      if (Reporter.getEscapeHtml()) {
        writer.print(Utils.escapeHtml(iterator.next()));
      } else {
        writer.print(iterator.next());
      }
    }
    writer.print("</div>");
  }

  /**
   * Writes the stack trace of an exception, with its HTML escaped. {@link Utils#shortStackTrace}
   * decides how much of the trace to keep.
   *
   * @param throwable the exception.
   */
  protected void writeStackTrace(Throwable throwable) {
    PrintWriter writer = writer();
    writer.print("<div class=\"stacktrace\">");
    writer.print(Utils.shortStackTrace(throwable, true));
    writer.print("</div>");
  }

  /**
   * Writes a {@code <th>} element with the given content and CSS classes. The content is HTML, and
   * this method does not escape it.
   *
   * @param html the HTML content.
   * @param cssClasses the CSS classes, separated by spaces.
   */
  protected void writeTableHeader(String html, String cssClasses) {
    writeTag("th", html, cssClasses);
  }

  /**
   * Writes a {@code <td>} element with the given content and no CSS class. The content is HTML, and
   * this method does not escape it.
   *
   * @param html the HTML content.
   */
  protected void writeTableData(String html) {
    writeTableData(html, null);
  }

  /**
   * Writes a {@code <td>} element with the given content and CSS classes. The content is HTML, and
   * this method does not escape it.
   *
   * @param html the HTML content.
   * @param cssClasses the CSS classes, separated by spaces, or {@code null} for no class.
   */
  protected void writeTableData(String html, @Nullable String cssClasses) {
    writeTag("td", html, cssClasses);
  }

  /**
   * Writes an HTML element with the given tag, content and CSS classes. The content is HTML, and
   * this method does not escape it.
   *
   * @param tag the name of the tag.
   * @param html the HTML content.
   * @param cssClasses the CSS classes, separated by spaces, or {@code null} for no class.
   */
  protected void writeTag(String tag, String html, @Nullable String cssClasses) {
    PrintWriter writer = writer();
    writer.print("<");
    writer.print(tag);
    if (cssClasses != null) {
      writer.print(" class=\"");
      writer.print(cssClasses);
      writer.print("\"");
    }
    writer.print(">");
    writer.print(html);
    writer.print("</");
    writer.print(tag);
    writer.print(">");
  }

  /** The results of one suite, with a {@link TestResult} for each test. */
  protected static class SuiteResult {
    private final String suiteName;
    private final List<TestResult> testResults = new ArrayList<>();
    private final ParallelMode mode;

    /**
     * Collects the results of a suite.
     *
     * @param suite the suite.
     */
    public SuiteResult(ISuite suite) {
      suiteName = suite.getName();
      mode = suite.getXmlSuite().getParallel();
      for (ISuiteResult suiteResult : suite.getResults().values()) {
        testResults.add(new TestResult(suiteResult.getTestContext()));
      }
    }

    /**
     * Returns the name of the suite.
     *
     * @return the name.
     */
    public String getSuiteName() {
      return suiteName;
    }

    /**
     * Returns the results of each test of the suite.
     *
     * @return the results. The list can be empty.
     */
    public List<TestResult> getTestResults() {
      return testResults;
    }

    /**
     * Returns the parallel mode of the suite.
     *
     * @return the parallel mode.
     */
    public ParallelMode getParallelMode() {
      return mode;
    }

    /** @return The time from the earliest test start to the latest test end, or 0 when empty */
    public long getElapsedDuration() {
      if (testResults.isEmpty()) {
        return 0;
      }
      Instant earliestStart = testResults.get(0).getStartInstant();
      Instant latestEnd = testResults.get(0).getEndInstant();
      for (int i = 1; i < testResults.size(); i++) {
        TestResult testResult = testResults.get(i);
        if (testResult.getStartInstant().isBefore(earliestStart)) {
          earliestStart = testResult.getStartInstant();
        }
        if (testResult.getEndInstant().isAfter(latestEnd)) {
          latestEnd = testResult.getEndInstant();
        }
      }
      return Duration.between(earliestStart, latestEnd).toMillis();
    }
  }

  /**
   * The results of one test, grouped by status, and by kind: configuration method or test method.
   * Each group is a list of {@link ClassResult}s.
   */
  protected static class TestResult {
    /** Orders results by class name, and then by method name, in the natural order of strings. */
    protected static final Comparator<ITestResult> RESULT_COMPARATOR =
        Comparator.comparing((ITestResult o) -> o.getTestClass().getName())
            .thenComparing(o -> o.getMethod().getMethodName());

    private final String testName;
    private final List<ClassResult> failedConfigurationResults;
    private final List<ClassResult> failedTestResults;
    private final List<ClassResult> skippedConfigurationResults;
    private final List<ClassResult> skippedTestResults;
    private final List<ClassResult> retriedTestResults;
    private final List<ClassResult> passedTestResults;
    private final int failedTestCount;
    private final int retriedTestCount;
    private final int skippedTestCount;
    private final int passedTestCount;
    private final long duration;
    private final Instant startInstant;
    private final Instant endInstant;
    private final String includedGroups;
    private final String excludedGroups;

    /**
     * Collects the results of a test. A skipped result that TestNG retried counts as retried, not
     * as skipped.
     *
     * @param context the context of the test.
     */
    public TestResult(ITestContext context) {
      testName = context.getName();

      Set<ITestResult> failedConfigurations = context.getFailedConfigurations().getAllResults();
      Set<ITestResult> failedTests = context.getFailedTests().getAllResults();
      Set<ITestResult> skippedConfigurations = context.getSkippedConfigurations().getAllResults();
      Set<ITestResult> rawSkipped = context.getSkippedTests().getAllResults();
      Set<ITestResult> skippedTests = pruneSkipped(rawSkipped);
      Set<ITestResult> retriedTests = pruneRetried(rawSkipped);

      Set<ITestResult> passedTests = context.getPassedTests().getAllResults();

      failedConfigurationResults = groupResults(failedConfigurations);
      failedTestResults = groupResults(failedTests);
      skippedConfigurationResults = groupResults(skippedConfigurations);
      skippedTestResults = groupResults(skippedTests);
      retriedTestResults = groupResults(retriedTests);
      passedTestResults = groupResults(passedTests);

      failedTestCount = failedTests.size();
      retriedTestCount = retriedTests.size();
      skippedTestCount = skippedTests.size();
      passedTestCount = passedTests.size();

      startInstant = context.getStartInstant();
      endInstant = Utils.requireEndInstantOf(context);
      duration = Duration.between(startInstant, endInstant).toMillis();

      includedGroups = formatGroups(context.getIncludedGroups());
      excludedGroups = formatGroups(context.getExcludedGroups());
    }

    private static Set<ITestResult> pruneSkipped(Set<ITestResult> results) {
      return results.stream().filter(result -> !result.wasRetried()).collect(Collectors.toSet());
    }

    private static Set<ITestResult> pruneRetried(Set<ITestResult> results) {
      return results.stream().filter(ITestResult::wasRetried).collect(Collectors.toSet());
    }

    /**
     * Groups results by class, and then by method name. It first sorts them with {@link
     * #RESULT_COMPARATOR}.
     *
     * @param results the results.
     * @return a {@link ClassResult} for each class. The list is empty when {@code results} is
     *     empty.
     */
    protected List<ClassResult> groupResults(Set<ITestResult> results) {
      List<ClassResult> classResults = new ArrayList<>();
      if (!results.isEmpty()) {
        List<MethodResult> resultsPerClass = new ArrayList<>();
        List<ITestResult> resultsPerMethod = new ArrayList<>();

        List<ITestResult> resultsList = new ArrayList<>(results);
        resultsList.sort(RESULT_COMPARATOR);
        Iterator<ITestResult> resultsIterator = resultsList.iterator();
        if (!resultsIterator.hasNext()) {
          throw new IllegalStateException("There should have been at-least 1 result");
        }

        ITestResult result = resultsIterator.next();
        resultsPerMethod.add(result);

        String previousClassName = result.getTestClass().getName();
        String previousMethodName = result.getMethod().getMethodName();
        while (resultsIterator.hasNext()) {
          result = resultsIterator.next();

          String className = result.getTestClass().getName();
          if (!previousClassName.equals(className)) {
            // A new class also starts a new method.
            if (resultsPerMethod.isEmpty()) {
              throw new IllegalStateException("Results per method should NOT have been empty");
            }
            resultsPerClass.add(new MethodResult(resultsPerMethod));
            resultsPerMethod = new ArrayList<>();

            classResults.add(new ClassResult(previousClassName, resultsPerClass));
            resultsPerClass = new ArrayList<>();

            previousClassName = className;
            previousMethodName = result.getMethod().getMethodName();
          } else {
            String methodName = result.getMethod().getMethodName();
            if (!previousMethodName.equals(methodName)) {
              if (resultsPerMethod.isEmpty()) {
                throw new IllegalStateException("Results per method should NOT have been empty");
              }
              resultsPerClass.add(new MethodResult(resultsPerMethod));
              resultsPerMethod = new ArrayList<>();

              previousMethodName = methodName;
            }
          }
          resultsPerMethod.add(result);
        }
        if (resultsPerMethod.isEmpty()) {
          throw new IllegalStateException("Results per method should NOT have been empty");
        }
        resultsPerClass.add(new MethodResult(resultsPerMethod));
        classResults.add(new ClassResult(previousClassName, resultsPerClass));
      }
      return classResults;
    }

    /**
     * Returns the name of the test.
     *
     * @return the name.
     */
    public String getTestName() {
      return testName;
    }

    /**
     * Returns the results of the failed configuration methods.
     *
     * @return the results. The list can be empty.
     */
    public List<ClassResult> getFailedConfigurationResults() {
      return failedConfigurationResults;
    }

    /**
     * Returns the results of the failed tests.
     *
     * @return the results. The list can be empty.
     */
    public List<ClassResult> getFailedTestResults() {
      return failedTestResults;
    }

    /**
     * Returns the results of the skipped configuration methods.
     *
     * @return the results. The list can be empty.
     */
    public List<ClassResult> getSkippedConfigurationResults() {
      return skippedConfigurationResults;
    }

    /**
     * Returns the results of the skipped tests that TestNG did not retry.
     *
     * @return the results. The list can be empty.
     */
    public List<ClassResult> getSkippedTestResults() {
      return skippedTestResults;
    }

    /**
     * Returns the results of the skipped tests that TestNG retried.
     *
     * @return the results. The list can be empty.
     */
    public List<ClassResult> getRetriedTestResults() {
      return retriedTestResults;
    }

    /**
     * Returns the results of the passed tests.
     *
     * @return the results. The list can be empty.
     */
    public List<ClassResult> getPassedTestResults() {
      return passedTestResults;
    }

    /**
     * Returns the number of failed tests.
     *
     * @return the number.
     */
    public int getFailedTestCount() {
      return failedTestCount;
    }

    /**
     * Returns the number of skipped tests that TestNG did not retry.
     *
     * @return the number.
     */
    public int getSkippedTestCount() {
      return skippedTestCount;
    }

    /**
     * Returns the number of skipped tests that TestNG retried.
     *
     * @return the number.
     */
    public int getRetriedTestCount() {
      return retriedTestCount;
    }

    /**
     * Returns the number of passed tests.
     *
     * @return the number.
     */
    public int getPassedTestCount() {
      return passedTestCount;
    }

    /**
     * Returns the time from the start to the end of the test.
     *
     * @return the time, in milliseconds.
     */
    public long getDuration() {
      return duration;
    }

    public Instant getStartInstant() {
      return startInstant;
    }

    public Instant getEndInstant() {
      return endInstant;
    }

    /**
     * Returns the groups that the test includes.
     *
     * @return the groups, separated by a comma and a space.
     */
    public String getIncludedGroups() {
      return includedGroups;
    }

    /**
     * Returns the groups that the test excludes.
     *
     * @return the groups, separated by a comma and a space.
     */
    public String getExcludedGroups() {
      return excludedGroups;
    }

    /**
     * Joins groups, with a comma and a space between them.
     *
     * @param groups the groups.
     * @return the joined groups, or an empty string when there are none.
     */
    protected String formatGroups(String[] groups) {
      if (groups.length == 0) {
        return "";
      }

      StringBuilder builder = new StringBuilder();
      builder.append(groups[0]);
      for (int i = 1; i < groups.length; i++) {
        builder.append(", ").append(groups[i]);
      }
      return builder.toString();
    }
  }

  /** The results of one class, with a {@link MethodResult} for each method. */
  protected static class ClassResult {
    private final String className;
    private final List<MethodResult> methodResults;

    /**
     * Creates the result of a class.
     *
     * @param className the name of the class.
     * @param methodResults the results of each method. The list must not be empty.
     */
    public ClassResult(String className, List<MethodResult> methodResults) {
      this.className = className;
      this.methodResults = methodResults;
    }

    /**
     * Returns the name of the class.
     *
     * @return the name.
     */
    public String getClassName() {
      return className;
    }

    /**
     * Returns the results of each method of the class.
     *
     * @return the list that the constructor got.
     */
    public List<MethodResult> getMethodResults() {
      return methodResults;
    }
  }

  /** The results of one method. */
  protected static class MethodResult {
    private final List<ITestResult> results;

    /**
     * Creates the result of a method.
     *
     * @param results the results. The list must not be empty.
     */
    public MethodResult(List<ITestResult> results) {
      this.results = results;
    }

    /**
     * Returns the results of the method.
     *
     * @return the list that the constructor got.
     */
    public List<ITestResult> getResults() {
      return results;
    }
  }
}
