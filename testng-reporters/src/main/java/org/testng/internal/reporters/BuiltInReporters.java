package org.testng.internal.reporters;

import java.util.ArrayList;
import java.util.List;
import org.testng.IReporter;
import org.testng.ITestListener;
import org.testng.internal.RuntimeBehavior;
import org.testng.reporters.EmailableReporter2;
import org.testng.reporters.JUnitReportReporter;
import org.testng.reporters.JUnitXMLReporter;
import org.testng.reporters.PerSuiteXMLReporter;
import org.testng.reporters.TestHTMLReporter;
import org.testng.reporters.XMLReporter;
import org.testng.reporters.jq.Main;

/**
 * Supplies the HTML, XML and JUnit reporters of a default run.
 *
 * <p>{@link DefaultReporters} loads this class by its name. It is for the use of TestNG only.
 */
public final class BuiltInReporters implements DefaultReporters {

  @Override
  public List<Class<? extends IReporter>> suiteReporters(boolean resultsPerSuite) {
    List<Class<? extends IReporter>> result = new ArrayList<>();
    result.add(Main.class);
    result.add(resultsPerSuite ? PerSuiteXMLReporter.class : XMLReporter.class);
    if (RuntimeBehavior.useEmailableReporter()) {
      result.add(EmailableReporter2.class);
    }
    result.add(JUnitReportReporter.class);
    return result;
  }

  @Override
  public List<ITestListener> testListeners() {
    return List.of(new TestHTMLReporter(), new JUnitXMLReporter());
  }
}
