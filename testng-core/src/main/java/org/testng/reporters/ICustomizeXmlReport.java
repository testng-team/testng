package org.testng.reporters;

import org.testng.ITestResult;

/** Adds custom XML elements to each {@code <test-method>} element of the XML report. */
public interface ICustomizeXmlReport {

  /**
   * Adds custom XML elements for one result. The XML report calls this method at the end of the
   * {@code <test-method>} element of the result.
   *
   * @param xmlBuffer the buffer of the report. Its open element is the {@code <test-method>}
   *     element.
   * @param testResult the result.
   */
  void addCustomTagsFor(XMLStringBuffer xmlBuffer, ITestResult testResult);
}
