package org.testng.reporters;

import org.testng.ITestResult;

/**
 * Adds custom XML elements to each {@code <test-method>} element of the XML report. {@link
 * XMLSuiteResultWriter} calls this method on the object that its constructor gets. The XML
 * reporters of TestNG pass themselves. So TestNG does not call a listener that only implements this
 * interface.
 */
public interface ICustomizeXmlReport {

  /**
   * Adds custom XML elements for one result. {@link XMLSuiteResultWriter} calls this method at the
   * end of the {@code <test-method>} element of the result.
   *
   * @param xmlBuffer the buffer of the report. Its open element is the {@code <test-method>}
   *     element.
   * @param testResult the result.
   */
  void addCustomTagsFor(XMLStringBuffer xmlBuffer, ITestResult testResult);
}
