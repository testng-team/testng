package org.testng.reporters.jq;

import java.util.List;
import org.testng.IInvokedMethod;
import org.testng.ISuite;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.internal.Utils;
import org.testng.reporters.XMLStringBuffer;

/**
 * The panel that lists the methods that ran in each suite, in the order that they started. It
 * starts a new block each time the test class changes, so a class can appear more than once.
 */
public class ChronologicalPanel extends BaseMultiSuitePanel {

  /**
   * Creates the panel.
   *
   * @param model the data of the report.
   */
  public ChronologicalPanel(Model model) {
    super(model);
  }

  @Override
  public String getPrefix() {
    return "chronological-";
  }

  @Override
  public String getHeader(ISuite suite) {
    return "Methods in chronological order";
  }

  @Override
  void writeContent(ISuite suite, XMLStringBuffer xsb) {
    List<IInvokedMethod> invokedMethods = suite.getAllInvokedMethods();

    invokedMethods.sort(
        (m1, m2) ->
            (int) (m1.getTestResult().getStartMillis() - m2.getTestResult().getStartMillis()));

    String currentClass = "";
    long start = 0;
    for (IInvokedMethod im : invokedMethods) {
      ITestNGMethod m = im.getTestMethod();
      String cls = extractMethodType(m);
      ITestResult tr = im.getTestResult();
      String methodName = Model.getTestResultName(tr);

      String testClassName = Utils.requireTestClassOf(m).getName();
      if (!testClassName.equals(currentClass)) {
        if (!"".equals(currentClass)) {
          xsb.pop(D);
        }
        xsb.push(D, C, "chronological-class");
        xsb.addRequired(D, testClassName, C, "chronological-class-name");
        currentClass = testClassName;
      }
      xsb.push(D, C, cls);
      if (tr.getStatus() == ITestResult.FAILURE) {
        xsb.push("img", "src", Model.getImage("failed"));
        xsb.pop("img");
      }

      // Only a failed method gets an image. A skipped method can also appear here, for example
      // one that threw SkipException. It gets no image.

      xsb.addRequired(S, methodName, C, "method-name");
      if (start == 0) {
        start = tr.getStartMillis();
      }
      xsb.addRequired(S, tr.getStartMillis() - start + " ms", C, "method-start");
      xsb.pop(D);
    }
    // Close the block of the last class. The loop closes a block only when the class changes.
    // Neither toXML() nor addBuffer() closes a tag that is still open.
    if (!"".equals(currentClass)) {
      xsb.pop(D);
    }
  }

  private static String extractMethodType(ITestNGMethod m) {
    String cls = "test-method";
    if (m.isBeforeSuiteConfiguration()) {
      cls = "configuration-suite before";
    } else if (m.isAfterSuiteConfiguration()) {
      cls = "configuration-suite after";
    } else if (m.isBeforeTestConfiguration()) {
      cls = "configuration-test before";
    } else if (m.isAfterTestConfiguration()) {
      cls = "configuration-test after";
    } else if (m.isBeforeClassConfiguration()) {
      cls = "configuration-class before";
    } else if (m.isAfterClassConfiguration()) {
      cls = "configuration-class after";
    } else if (m.isBeforeMethodConfiguration()) {
      cls = "configuration-method before";
    } else if (m.isAfterMethodConfiguration()) {
      cls = "configuration-method after";
    }
    return cls;
  }

  @Override
  public String getNavigatorLink(ISuite suite) {
    return "Chronological view";
  }
}
