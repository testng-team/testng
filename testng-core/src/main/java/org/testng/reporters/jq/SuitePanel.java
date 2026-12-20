package org.testng.reporters.jq;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.testng.ISuite;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.annotations.CustomAttribute;
import org.testng.internal.Utils;
import org.testng.internal.reporters.ParameterSnapshots;
import org.testng.reporters.XMLStringBuffer;
import org.testng.util.Strings;

/**
 * The panel that shows the test results of each suite, grouped by class. It shows the classes of
 * the failed results first, then of the skipped, then of the passed. Each result shows the method
 * name, the values, the custom attributes and the description. A result that did not pass and has
 * an exception also shows its short stack trace.
 */
public class SuitePanel extends BasePanel {

  private static final String PASSED = "passed";
  private static final String SKIPPED = "skipped";
  private static final String FAILED = "failed";

  /**
   * Creates the panel.
   *
   * @param model the data of the report.
   */
  public SuitePanel(Model model) {
    super(model);
  }

  @Override
  public void generate(XMLStringBuffer xsb) {
    for (ISuite suite : getSuites()) {
      generateSuitePanel(suite, xsb);
    }
  }

  private void generateSuitePanel(ISuite suite, XMLStringBuffer xsb) {
    String divName = suiteToTag(suite);
    xsb.push(D, C, "panel " + divName, "panel-name", "suite-" + divName);
    String[] statuses = new String[] {FAILED, SKIPPED, PASSED};
    ResultsByClass[] results =
        new ResultsByClass[] {
          getModel().getFailedResultsByClass(suite),
          getModel().getSkippedResultsByClass(suite),
          getModel().getPassedResultsByClass(suite),
        };

    for (int i = 0; i < results.length; i++) {
      ResultsByClass byClass = results[i];
      for (Class<?> c : byClass.getClasses()) {
        generateClassPanel(c, byClass.getResults(c), xsb, statuses[i], suite);
      }
    }
    xsb.pop(D);
  }

  private void generateClassPanel(
      Class<?> c, List<ITestResult> results, XMLStringBuffer xsb, String status, ISuite suite) {
    xsb.push(D, C, "suite-" + suiteToTag(suite) + "-class-" + status);
    xsb.push(D, C, "main-panel-header rounded-window-top");

    // The icon of the status
    xsb.addEmptyElement("img", "src", Model.getImage(status));
    xsb.addOptional(S, c.getName(), C, "class-name");
    xsb.pop(D);

    xsb.push(D, C, "main-panel-content rounded-window-bottom");

    for (ITestResult tr : results) {
      generateMethod(tr, xsb);
    }
    xsb.pop(D);
    xsb.pop(D);
  }

  private void generateMethod(ITestResult tr, XMLStringBuffer xsb) {
    xsb.push(D, C, "method");
    xsb.push(D, C, "method-content");
    xsb.push("a", "name", Model.getTestResultName(tr));
    xsb.pop("a");
    ITestNGMethod method = tr.getMethod();
    xsb.addOptional(S, method.getMethodName(), C, "method-name");

    // Parameters? When TestNG holds a snapshot, they are the values as they were when the
    // invocation started. See ParameterSnapshots#reportedParametersOf.
    List<String> values = ParameterSnapshots.reportedPlainValuesOf(tr);
    if (!values.isEmpty()) {
      xsb.addOptional(S, "(" + String.join(",", values) + ")", C, "parameters");
    }

    CustomAttribute[] attributes = method.getAttributes();
    if (attributes != null && attributes.length > 0) {
      String text =
          Arrays.stream(attributes)
              .map(
                  attribute ->
                      "{ " + attribute.name() + ", " + Arrays.toString(attribute.values()) + " }")
              .collect(Collectors.joining(", "));
      xsb.addOptional(S, Utils.escapeHtml("(" + text + ")"), C, "parameters");
    }

    // Exception?
    if (tr.getStatus() != ITestResult.SUCCESS && tr.getThrowable() != null) {
      xsb.addOptional(D, Utils.shortStackTrace(tr.getThrowable(), true) + "\n", C, "stack-trace");
    }

    // Description?
    String description = method.getDescription();
    if (!Strings.isNullOrEmpty(description)) {
      xsb.push("em");
      xsb.addString("(" + description + ")");
      xsb.pop("em");
    }

    xsb.pop(D);
    xsb.pop(D);
  }
}
