package org.testng.reporters.jq;

import java.util.List;
import org.testng.ISuite;
import org.testng.ITestResult;
import org.testng.Reporter;
import org.testng.reporters.XMLStringBuffer;

/**
 * The panel that shows the {@link Reporter#log} output of the test results of each suite. It shows
 * only the results that have output. {@link Model#getAllTestResults(ISuite)} gives the results.
 */
public class ReporterPanel extends BaseMultiSuitePanel {

  /**
   * Creates the panel.
   *
   * @param model the data of the report.
   */
  public ReporterPanel(Model model) {
    super(model);
  }

  @Override
  public String getPrefix() {
    return "reporter-";
  }

  @Override
  public String getHeader(ISuite suite) {
    return "Reporter output for " + suite.getName();
  }

  @Override
  void writeContent(ISuite suite, XMLStringBuffer xsb) {
    for (ITestResult tr : getModel().getAllTestResults(suite)) {
      List<String> lines = Reporter.getOutput(tr);
      if (!lines.isEmpty()) {
        xsb.push(D, C, "reporter-method-div");
        xsb.addRequired(S, Model.getTestResultName(tr), C, "reporter-method-name");
        xsb.push(D, C, "reporter-method-output-div");
        for (String output : lines) {
          xsb.addRequired(S, output, C, "reporter-method-output");
        }
        xsb.pop(D);
        xsb.pop(D);
      }
    }
  }

  @Override
  public String getNavigatorLink(ISuite suite) {
    return "Reporter output";
  }
}
