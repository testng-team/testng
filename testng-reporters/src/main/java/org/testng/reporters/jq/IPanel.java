package org.testng.reporters.jq;

import org.testng.reporters.XMLStringBuffer;

/** A part of the HTML report. */
public interface IPanel {
  /**
   * Writes this panel into the report.
   *
   * @param xsb the buffer of the report.
   */
  void generate(XMLStringBuffer xsb);
}
