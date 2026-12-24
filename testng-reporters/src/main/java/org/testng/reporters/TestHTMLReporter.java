package org.testng.reporters;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.testng.ITestContext;
import org.testng.ITestListener;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.Reporter;
import org.testng.annotations.CustomAttribute;
import org.testng.internal.Utils;
import org.testng.internal.reporters.ParameterSnapshots;
import org.testng.internal.reporters.ReportPathResolver;
import org.testng.log4testng.Logger;

/**
 * A listener that writes an HTML page for each {@code <test>}, when the test finishes. It writes
 * the page to the directory that {@link ITestContext#getOutputDirectory()} returns. By default,
 * that is the output directory of the suite. The file name is the name of the test, passed through
 * {@link ReportPathResolver#component}, followed by {@code .html}.
 *
 * <p>The page links to {@code testng.css} in the parent directory. This listener writes that style
 * sheet next to the output directory of the suite, when the file does not exist yet.
 *
 * <p>With the default listeners on and the default test runner factory, TestNG adds a new instance
 * of this listener to each {@code <test>}.
 */
public class TestHTMLReporter implements ITestListener {
  private static final Comparator<ITestResult> NAME_COMPARATOR = new NameComparator();
  private static final Comparator<ITestResult> CONFIGURATION_COMPARATOR =
      new ConfigurationComparator();

  private @Nullable ITestContext m_testContext;

  /////
  // implements ITestListener
  //
  @Override
  public void onStart(ITestContext context) {
    m_testContext = context;
    // This listener writes the page when the context finishes. The page lists the values that each
    // invocation ran with, so it reads the snapshots that TestNG took when the invocations started.
    // The page lists no configuration method that passed, so a request for live snapshots is
    // enough. See ParameterSnapshots#requestCapture.
    ParameterSnapshots.requestCaptureFor(context.getSuite());
  }

  @Override
  public void onFinish(ITestContext context) {
    ITestContext testContext = Objects.requireNonNull(m_testContext, "onStart() has not run");
    try {
      validateDirectory(testContext.getOutputDirectory());
    } catch (ReportPathResolver.InspectionException e) {
      log(e.getMessage());
      return;
    }
    writeReport(
        testContext,
        null /* host */,
        testContext.getOutputDirectory(),
        context.getFailedConfigurations().getAllResults(),
        context.getSkippedConfigurations().getAllResults(),
        context.getPassedTests().getAllResults(),
        context.getFailedTests().getAllResults(),
        context.getSkippedTests().getAllResults(),
        context.getFailedButWithinSuccessPercentageTests().getAllResults());
    writeStylesheet(testContext);
  }

  /**
   * Writes the style sheet of the page, or logs an error. It uses the directory of the suite, not
   * of the page: a test runner can send the page anywhere, and TestNG must not write next to such a
   * directory.
   */
  private static void writeStylesheet(ITestContext context) {
    Path outputDirectory = Path.of(context.getSuite().getOutputDirectory()).getParent();
    if (outputDirectory == null) {
      return;
    }
    try {
      HtmlHelper.generateStylesheet(outputDirectory.toString());
    } catch (IOException e) {
      Logger.getLogger(TestHTMLReporter.class)
          .error("Cannot write the style sheet of the HTML report in " + outputDirectory, e);
    }
  }

  /**
   * Checks the directory of the page before {@link #onFinish} writes the page. See {@link
   * ReportPathResolver#validateDirectory}.
   *
   * @param outputDirectory the directory of the page.
   * @throws org.testng.TestNGException when the directory is not usable. For an {@link
   *     ReportPathResolver.InspectionException}, {@code onFinish} logs the message and writes no
   *     page. It does not catch other exceptions.
   */
  protected void validateDirectory(String outputDirectory) {
    ReportPathResolver.validateDirectory(outputDirectory);
  }

  /**
   * Writes the page. {@link #onFinish} calls it with the results of the context, after {@link
   * #validateDirectory} passes. This implementation calls {@link #generateLog}.
   *
   * @param testContext the context of the test.
   * @param host the remote host to show on the page, or {@code null} for none. {@code onFinish}
   *     passes {@code null}.
   * @param outputDirectory the directory to write the page to.
   * @param failedConfigurations the results of the configuration methods that failed.
   * @param skippedConfigurations the results of the configuration methods that TestNG skipped.
   * @param passedTests the results of the test methods that passed.
   * @param failedTests the results of the test methods that failed.
   * @param skippedTests the results of the test methods that TestNG skipped.
   * @param failedButWithinSuccessPercentageTests the results of the test methods that failed within
   *     the success percentage.
   */
  protected void writeReport(
      ITestContext testContext,
      @Nullable String host,
      String outputDirectory,
      Collection<ITestResult> failedConfigurations,
      Collection<ITestResult> skippedConfigurations,
      Collection<ITestResult> passedTests,
      Collection<ITestResult> failedTests,
      Collection<ITestResult> skippedTests,
      Collection<ITestResult> failedButWithinSuccessPercentageTests) {
    generateLog(
        testContext,
        host,
        outputDirectory,
        failedConfigurations,
        skippedConfigurations,
        passedTests,
        failedTests,
        skippedTests,
        failedButWithinSuccessPercentageTests);
  }
  //
  // implements ITestListener
  /////

  private static String getOutputFile(ITestContext context) {
    return ReportPathResolver.component(context.getName()) + ".html";
  }

  /**
   * Writes an HTML table with one row for each result.
   *
   * <p>The table has five columns. A row for a method without custom attributes has an empty
   * Attribute(s) cell, so each cell stays under its own header. The time column shows whole
   * seconds, rounded down.
   *
   * @param pw the writer of the page.
   * @param title the title of the table.
   * @param tests the results. When it is a {@link List}, this method sorts it in place with {@code
   *     comparator}. It does not sort any other collection.
   * @param cssClass the end of the CSS class of the table. The class is {@code invocation-}
   *     followed by this value.
   * @param comparator the order of the rows. This method uses it only when {@code tests} is a
   *     {@link List}.
   */
  public static void generateTable(
      PrintWriter pw,
      String title,
      Collection<ITestResult> tests,
      String cssClass,
      Comparator<ITestResult> comparator) {
    pw.append("<table width='100%' border='1' class='invocation-")
        .append(cssClass)
        .append("'>\n")
        .append("<tr><td colspan='5' align='center'><b>")
        .append(title)
        .append("</b></td></tr>\n")
        .append("<tr>")
        .append("<td><b>Test method</b></td>\n")
        .append("<td><b>Attribute(s)</b></td>\n")
        .append("<td width=\"30%\"><b>Exception</b></td>\n")
        .append("<td width=\"10%\"><b>Time (seconds)</b></td>\n")
        .append("<td><b>Instance</b></td>\n")
        .append("</tr>\n");

    if (tests instanceof List) {
      ((List<ITestResult>) tests).sort(comparator);
    }

    // The exception cell of each row uses these.
    String id;
    Throwable tw;

    for (ITestResult tr : tests) {
      pw.append("<tr>\n");

      // Test method
      ITestNGMethod method = tr.getMethod();

      String name = method.getMethodName();
      pw.append("<td title='")
          .append(tr.getTestClass().getName())
          .append(".")
          .append(name)
          .append("()'>")
          .append("<b>")
          .append(name)
          .append("</b>");

      // Test class
      String testClass = tr.getTestClass().getName();
      if (testClass != null) {
        pw.append("<br>").append("Test class: ").append(testClass);

        // Test name
        String testName = tr.getTestName();
        if (testName != null) {
          pw.append(" (").append(testName).append(")");
        }
      }

      // Method description
      if (!Utils.isStringEmpty(method.getDescription())) {
        pw.append("<br>").append("Test method: ").append(method.getDescription());
      }

      // The values that the invocation ran with. When TestNG holds a snapshot, they are the values
      // as they were when the invocation started. See ParameterSnapshots#reportedParametersOf.
      List<String> parameters = ParameterSnapshots.reportedPlainValuesOf(tr);
      if (!parameters.isEmpty()) {
        pw.append("<br>Parameters: ").append(Utils.escapeHtml(String.join(", ", parameters)));
      }

      //
      // The output that the test wrote with Reporter.log()
      //
      {
        List<String> output = Reporter.getOutput(tr);
        if (!output.isEmpty()) {
          pw.append("<br/>");
          // A link that shows or hides the output of this result. A second link flips each box of
          // class "log" on the page, also the boxes of custom attributes.
          String divId = "Output-" + tr.hashCode();
          pw.append("\n<a href=\"#")
              .append(divId)
              .append("\"")
              .append(" onClick='toggleBox(\"")
              .append(divId)
              .append("\", this, \"Show output\", \"Hide output\");'>")
              .append("Show output</a>\n")
              .append("\n<a href=\"#")
              .append(divId)
              .append("\"")
              .append(" onClick=\"toggleAllBoxes();\">Show all outputs</a>\n");

          // The output, one Reporter.log() entry at a time
          pw.append("<div class='log' id=\"").append(divId).append("\">\n");
          for (String s : output) {
            pw.append(s).append("<br/>\n");
          }
          pw.append("</div>\n");
        }
      }

      pw.append("</td>\n");

      // Custom attributes. A row gets this cell only when the method has some.
      CustomAttribute[] attributes = method.getAttributes();
      if (attributes != null && attributes.length > 0) {
        pw.append("<td>");
        String divId = "attributes-" + tr.hashCode();
        pw.append("\n<a href=\"#")
            .append(divId)
            .append("\"")
            .append(" onClick='toggleBox(\"")
            .append(divId)
            .append("\", this, \"Show attributes\", \"Hide attributes\");'>")
            .append("Show attributes</a>\n")
            .append("\n<a href=\"#")
            .append(divId)
            .append("\"></a>");
        pw.append("<div class='log' id=\"").append(divId).append("\">\n");
        Arrays.stream(attributes)
            .map(
                attribute ->
                    "name: " + attribute.name() + ", value:" + Arrays.toString(attribute.values()))
            .forEach(
                line -> {
                  pw.append(Utils.escapeHtml(line));
                  pw.append("<br>");
                });
        pw.append("</div>");
        pw.append("</td>");
      } else {
        pw.append("<td></td>");
      }

      // Exception
      tw = tr.getThrowable();
      String stackTrace;
      String fullStackTrace;

      id = "stack-trace" + tr.hashCode();
      pw.append("<td>");

      if (null != tw) {
        fullStackTrace = Utils.longStackTrace(tw, true);
        stackTrace = "<div><pre>" + Utils.shortStackTrace(tw, true) + "</pre></div>";

        pw.append(stackTrace);
        // A link that shows or hides the full stack trace
        pw.append("<a href='#' onClick='toggleBox(\"")
            .append(id)
            .append(
                "\", this, \"Click to show all stack frames\", \"Click to hide stack frames\")'>")
            .append("Click to show all stack frames")
            .append("</a>\n")
            .append("<div class='stack-trace' id='")
            .append(id)
            .append("'>")
            .append("<pre>")
            .append(fullStackTrace)
            .append("</pre>")
            .append("</div>");
      }

      pw.append("</td>\n");

      // Time, in whole seconds
      long time = (tr.getEndMillis() - tr.getStartMillis()) / 1000;
      String strTime = Long.toString(time);
      pw.append("<td>").append(strTime).append("</td>\n");

      // Instance
      Object instance = tr.getInstance();
      pw.append("<td>").append(Objects.toString(instance)).append("</td>");

      pw.append("</tr>\n");
    }

    pw.append("</table><p>\n");
  }

  private static String arrayToString(String[] array) {
    StringBuilder result = new StringBuilder();
    for (String element : array) {
      result.append(element).append(" ");
    }

    return result.toString();
  }

  private static final String HEAD =
      "\n<style type=\"text/css\">\n"
          + ".log { display: none;} \n"
          + ".stack-trace { display: none;} \n"
          + "</style>\n"
          + "<script type=\"text/javascript\">\n"
          + "<!--\n"
          + "function flip(e) {\n"
          + "  current = e.style.display;\n"
          + "  if (current == 'block') {\n"
          + "    e.style.display = 'none';\n"
          + "    return 0;\n"
          + "  }\n"
          + "  else {\n"
          + "    e.style.display = 'block';\n"
          + "    return 1;\n"
          + "  }\n"
          + "}\n"
          + "\n"
          + "function toggleBox(szDivId, elem, msg1, msg2)\n"
          + "{\n"
          + "  var res = -1;"
          + "  if (document.getElementById) {\n"
          + "    res = flip(document.getElementById(szDivId));\n"
          + "  }\n"
          + "  else if (document.all) {\n"
          + "    // this is the way old msie versions work\n"
          + "    res = flip(document.all[szDivId]);\n"
          + "  }\n"
          + "  if(elem) {\n"
          + "    if(res == 0) elem.innerHTML = msg1; else elem.innerHTML = msg2;\n"
          + "  }\n"
          + "\n"
          + "}\n"
          + "\n"
          + "function toggleAllBoxes() {\n"
          + "  if (document.getElementsByTagName) {\n"
          + "    d = document.getElementsByTagName('div');\n"
          + "    for (i = 0; i < d.length; i++) {\n"
          + "      if (d[i].className == 'log') {\n"
          + "        flip(d[i]);\n"
          + "      }\n"
          + "    }\n"
          + "  }\n"
          + "}\n"
          + "\n"
          + "// -->\n"
          + "</script>\n"
          + "\n";

  /**
   * Writes the page of one test. The page has a summary table, and then one table for each kind of
   * result that is not empty. The file name is the one that the class javadoc gives. When this
   * method cannot write the whole file, it logs an error and deletes the file.
   *
   * <p>The summary counts the tests that failed within the success percentage as passed. It reads
   * the counts from {@code testContext}, not from the collections.
   *
   * @param testContext the context of the test.
   * @param host the remote host to show on the page, or {@code null} for none.
   * @param outputDirectory the directory to write the page to.
   * @param failedConfs the results of the configuration methods that failed.
   * @param skippedConfs the results of the configuration methods that TestNG skipped.
   * @param passedTests the results of the test methods that passed.
   * @param failedTests the results of the test methods that failed.
   * @param skippedTests the results of the test methods that TestNG skipped.
   * @param percentageTests the results of the test methods that failed within the success
   *     percentage.
   */
  public static void generateLog(
      ITestContext testContext,
      @Nullable String host,
      String outputDirectory,
      Collection<ITestResult> failedConfs,
      Collection<ITestResult> skippedConfs,
      Collection<ITestResult> passedTests,
      Collection<ITestResult> failedTests,
      Collection<ITestResult> skippedTests,
      Collection<ITestResult> percentageTests) {
    Utils.writeUtf8File(
        outputDirectory,
        getOutputFile(testContext),
        file -> {
          PrintWriter page = new PrintWriter(file);
          writePage(
              page,
              testContext,
              host,
              failedConfs,
              skippedConfs,
              passedTests,
              failedTests,
              skippedTests,
              percentageTests);
          // A PrintWriter throws no exception.
          if (page.checkError()) {
            throw new IOException("The page is not complete");
          }
        });
  }

  private static void writePage(
      PrintWriter writer,
      ITestContext testContext,
      @Nullable String host,
      Collection<ITestResult> failedConfs,
      Collection<ITestResult> skippedConfs,
      Collection<ITestResult> passedTests,
      Collection<ITestResult> failedTests,
      Collection<ITestResult> skippedTests,
      Collection<ITestResult> percentageTests) {
    writer
        .append("<html>\n<head>\n")
        .append(HtmlHelper.CHARSET)
        .append("<title>TestNG:  ")
        .append(testContext.getName())
        .append("</title>\n")
        .append(HtmlHelper.getCssString())
        .append(HEAD)
        .append("</head>\n")
        .append("<body>\n");

    // This uses java.util.Date on purpose. The HTML report has always shown this timestamp.
    // Date.toString takes the short name of the time zone from TimeZone.getDisplayName. No
    // DateTimeFormatter pattern gives the same text.
    @SuppressWarnings("JavaUtilDate")
    String startedOn = Date.from(testContext.getStartInstant()).toString();
    long durationMillis = Utils.durationOf(testContext);
    int passed =
        testContext.getPassedTests().size()
            + testContext.getFailedButWithinSuccessPercentageTests().size();
    int failed = testContext.getFailedTests().size();
    int skipped = testContext.getSkippedTests().size();
    String hostLine =
        Utils.isStringEmpty(host) ? "" : "<tr><td>Remote host:</td><td>" + host + "</td>\n</tr>";

    writer
        .append("<h2 align='center'>")
        .append(testContext.getName())
        .append("</h2>")
        .append("<table border='1' align=\"center\">\n")
        .append("<tr>\n")
        //    .append("<td>Property
        // file:</td><td>").append(m_testRunner.getPropertyFileName()).append("</td>\n")
        //    .append("</tr><tr>\n")
        .append("<td>Tests passed/Failed/Skipped:</td><td>")
        .append(Integer.toString(passed))
        .append("/")
        .append(Integer.toString(failed))
        .append("/")
        .append(Integer.toString(skipped))
        .append("</td>\n")
        .append("</tr><tr>\n")
        .append("<td>Started on:</td><td>")
        .append(startedOn)
        .append("</td>\n")
        .append("</tr>\n")
        .append(hostLine)
        .append("<tr><td>Total time:</td><td>")
        .append(Long.toString(durationMillis / 1000))
        .append(" seconds (")
        .append(Long.toString(durationMillis))
        .append(" ms)</td>\n")
        .append("</tr><tr>\n")
        .append("<td>Included groups:</td><td>")
        .append(arrayToString(testContext.getIncludedGroups()))
        .append("</td>\n")
        .append("</tr><tr>\n")
        .append("<td>Excluded groups:</td><td>")
        .append(arrayToString(testContext.getExcludedGroups()))
        .append("</td>\n")
        .append("</tr>\n")
        .append("</table><p/>\n");

    writer.append("<small><i>(Hover the method name to see the test class name)</i></small><p/>\n");
    if (!failedConfs.isEmpty()) {
      generateTable(
          writer, "FAILED CONFIGURATIONS", failedConfs, "failed", CONFIGURATION_COMPARATOR);
    }
    if (!skippedConfs.isEmpty()) {
      generateTable(
          writer, "SKIPPED CONFIGURATIONS", skippedConfs, "skipped", CONFIGURATION_COMPARATOR);
    }
    if (!failedTests.isEmpty()) {
      generateTable(writer, "FAILED TESTS", failedTests, "failed", NAME_COMPARATOR);
    }
    if (!percentageTests.isEmpty()) {
      generateTable(
          writer,
          "FAILED TESTS BUT WITHIN SUCCESS PERCENTAGE",
          percentageTests,
          "percent",
          NAME_COMPARATOR);
    }
    if (!passedTests.isEmpty()) {
      generateTable(writer, "PASSED TESTS", passedTests, "passed", NAME_COMPARATOR);
    }
    if (!skippedTests.isEmpty()) {
      generateTable(writer, "SKIPPED TESTS", skippedTests, "skipped", NAME_COMPARATOR);
    }

    writer.append("</body>\n</html>");
  }

  private static void log(@Nullable String s) {
    Logger.getLogger(TestHTMLReporter.class).info("[TestHTMLReporter] " + s);
  }

  private static class NameComparator implements Comparator<ITestResult> {

    @Override
    public int compare(ITestResult o1, ITestResult o2) {
      String c1 = o1.getMethod().getMethodName();
      String c2 = o2.getMethod().getMethodName();
      return c1.compareTo(c2);
    }
  }

  private static class ConfigurationComparator implements Comparator<ITestResult> {

    @Override
    public int compare(ITestResult o1, ITestResult o2) {
      ITestNGMethod tm1 = o1.getMethod();
      ITestNGMethod tm2 = o2.getMethod();
      return annotationValue(tm2) - annotationValue(tm1);
    }

    private static int annotationValue(ITestNGMethod method) {
      if (method.isBeforeSuiteConfiguration()) {
        return 10;
      }
      if (method.isBeforeTestConfiguration()) {
        return 9;
      }
      if (method.isBeforeClassConfiguration()) {
        return 8;
      }
      if (method.isBeforeGroupsConfiguration()) {
        return 7;
      }
      if (method.isBeforeMethodConfiguration()) {
        return 6;
      }
      if (method.isAfterMethodConfiguration()) {
        return 5;
      }
      if (method.isAfterGroupsConfiguration()) {
        return 4;
      }
      if (method.isAfterClassConfiguration()) {
        return 3;
      }
      if (method.isAfterTestConfiguration()) {
        return 2;
      }
      if (method.isAfterSuiteConfiguration()) {
        return 1;
      }

      return 0;
    }
  }
}
