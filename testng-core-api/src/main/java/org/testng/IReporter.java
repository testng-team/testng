package org.testng;

import java.util.List;
import org.testng.reporters.IReporterConfig;
import org.testng.reporters.PojoReporterConfig;
import org.testng.xml.XmlSuite;

/**
 * A listener that writes a report. TestNG calls {@link #generateReport} after it runs all the
 * suites of a run.
 */
public interface IReporter extends ITestNGListener {
  /**
   * Writes a report of the suites.
   *
   * <p>When this method throws an {@link Exception}, TestNG prints it and calls the next reporter.
   *
   * @param xmlSuites the XML suites of the run.
   * @param suites the suites that ran, with their results.
   * @param outputDirectory the output directory of TestNG.
   */
  default void generateReport(
      List<XmlSuite> xmlSuites, List<ISuite> suites, String outputDirectory) {
    // not implemented
  }

  /**
   * Returns the configuration of this reporter.
   *
   * <p>The configuration object must follow the JavaBean rules: a getter and a setter for each
   * property, with the standard names. {@link org.testng.internal.ReporterConfig} needs them to
   * write the configuration as text, to read it back, and to create the reporter.
   *
   * @return the configuration object.
   */
  default IReporterConfig getConfig() {
    return new PojoReporterConfig(this);
  }
}
