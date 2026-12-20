package org.testng.reporters.jq;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.testng.ISuite;
import org.testng.ISuiteResult;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.internal.Utils;
import org.testng.reporters.XMLStringBuffer;
import org.testng.xml.XmlSuite;

/**
 * The panel that lists the test results of each suite by running time, the longest first. It also
 * shows the total running time of the suite. See {@link #maxTime}. A script on the page builds the
 * table with the Google Visualization API.
 */
public class TimesPanel extends BaseMultiSuitePanel {
  private Map<String, Long> m_totalTime = new HashMap<>();

  /**
   * Creates the panel.
   *
   * @param model the data of the report.
   */
  public TimesPanel(Model model) {
    super(model);
  }

  @Override
  public String getPrefix() {
    return "times-";
  }

  @Override
  public String getHeader(ISuite suite) {
    return "Times for " + suite.getName();
  }

  /**
   * Writes the script with the table data of one suite into {@code xsb}, one row at a time. When
   * the suite has test results, it also stores the running time of the suite for {@link #maxTime}.
   *
   * <p>It does not build the script as one String. The script has four {@code data.setCell} calls
   * for each result of the suite. For a large suite, that String would be the largest object of the
   * report.
   */
  private void js(ISuite suite, XMLStringBuffer xsb) {
    String functionName = "tableData_" + suiteToTag(suite);
    List<ITestResult> allTestResults = getModel().getAllTestResults(suite);
    allTestResults.sort((o1, o2) -> (int) (time(o2) - time(o1)));

    xsb.addString(
        "suiteTableInitFunctions.push('"
            + functionName
            + "');\n"
            + "function "
            + functionName
            + "() {\n"
            + "var data = new google.visualization.DataTable();\n"
            + "data.addColumn('number', 'Number');\n"
            + "data.addColumn('string', 'Method');\n"
            + "data.addColumn('string', 'Class');\n"
            + "data.addColumn('number', 'Time (ms)');\n"
            + "data.addRows("
            + allTestResults.size()
            + ");\n");

    int index = 0;
    // Use one builder for all rows. A row has about 160 characters. A new builder of the default
    // size would grow four times before the row fits.
    StringBuilder row = new StringBuilder(256);
    for (ITestResult tr : allTestResults) {
      ITestNGMethod m = tr.getMethod();
      long time = tr.getEndMillis() - tr.getStartMillis();
      row.setLength(0);
      row.append("data.setCell(")
          .append(index)
          .append(", 0, ")
          .append(index)
          .append(")\n")
          .append("data.setCell(")
          .append(index)
          .append(", 1, '")
          .append(m.getMethodName())
          .append("')\n")
          .append("data.setCell(")
          .append(index)
          .append(", 2, '")
          .append(Utils.requireTestClassOf(m).getName())
          .append("')\n")
          .append("data.setCell(")
          .append(index)
          .append(", 3, ")
          .append(time)
          .append(");\n");
      xsb.addString(row.toString());
      index++;
    }
    if (!allTestResults.isEmpty()) {
      // Assign the time, do not add to it. getContent is public, so this method can run more than
      // once for a suite. A suite with no test results gets no entry, and maxTime reads that as 0.
      m_totalTime.put(suite.getName(), runningTime(allTestResults));
    }

    xsb.addString(
        "window.suiteTableData['"
            + suiteToTag(suite)
            + "']"
            + "= { tableData: data, tableDiv: 'times-div-"
            + suiteToTag(suite)
            + "'}\n"
            + "return data;\n"
            + "}\n");
  }

  @Override
  void writeContent(ISuite suite, XMLStringBuffer xsb) {
    xsb.push(D, C, "times-div");
    xsb.push("script", "type", "text/javascript");
    js(suite, xsb);
    xsb.pop("script");
    long time = maxTime(suite);
    xsb.addRequired(
        S, String.format("Total running time: %s", prettyDuration(time)), C, "suite-total-time");
    xsb.push(D, "id", "times-div-" + suiteToTag(suite));
    xsb.pop(D);
    xsb.pop(D);
  }

  private String prettyDuration(long totalTime) {
    String result;
    if (totalTime < 1000) {
      result = totalTime + " ms";
    } else if (totalTime < 1000 * 60) {
      result = (totalTime / 1000) + " seconds";
    } else if (totalTime < 1000 * 60 * 60) {
      result = (totalTime / 1000 / 60) + " minutes";
    } else {
      result = (totalTime / 1000 / 60 / 60) + " hours";
    }
    return result;
  }

  @Override
  public String getNavigatorLink(ISuite suite) {
    return "Times";
  }

  private static long time(ITestResult o1) {
    return o1.getEndMillis() - o1.getStartMillis();
  }

  /**
   * Returns the time during which at least one of the results ran. Time in which results overlap
   * counts once. Results overlap when a suite runs classes, methods or instances in parallel. For
   * results that run one after another, the time is the sum of their durations. See GITHUB-1423.
   *
   * <p>This is not the elapsed time of the suite. A gap in which no test method ran does not count,
   * for example time in configuration methods or between two {@code <test>} tags.
   */
  private static long runningTime(List<ITestResult> results) {
    List<ITestResult> byStart = new ArrayList<>(results);
    byStart.sort(Comparator.comparingLong(ITestResult::getStartMillis));
    long total = 0;
    long spanStart = byStart.get(0).getStartMillis();
    long spanEnd = byStart.get(0).getEndMillis();
    for (ITestResult result : byStart.subList(1, byStart.size())) {
      if (result.getStartMillis() > spanEnd) {
        total += spanEnd - spanStart;
        spanStart = result.getStartMillis();
        spanEnd = result.getEndMillis();
      } else {
        spanEnd = Math.max(spanEnd, result.getEndMillis());
      }
    }
    return total + (spanEnd - spanStart);
  }

  /**
   * Returns the total running time of a suite. It is 0 when {@link #js} stored no time for the
   * suite. With {@code parallel="tests"}, it is the duration of the longest {@code <test>}.
   * Otherwise it is the time that {@link #runningTime(List)} gave.
   */
  private long maxTime(ISuite suite) {
    boolean testsInParallel = XmlSuite.ParallelMode.TESTS.equals(suite.getXmlSuite().getParallel());
    Long result = m_totalTime.get(suite.getName());
    // The suite has no test results.
    if (result == null) {
      return 0L;
    }
    if (!testsInParallel) {
      return result;
    }
    return suite.getResults().values().stream()
        .map(ISuiteResult::getTestContext)
        .mapToLong(Utils::durationOf)
        .max()
        .orElse(result);
  }
}
