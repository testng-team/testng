package org.testng.reporters.jq;

import org.jspecify.annotations.Nullable;
import org.testng.ISuite;
import org.testng.internal.Utils;
import org.testng.reporters.XMLStringBuffer;

/**
 * The panel that shows the XML of each suite, as {@link org.testng.xml.XmlSuite#toXml()} writes it.
 * The header is the file name of the suite. The navigator link shows the part of the file name
 * after the last "/". For a suite without a file name, the header is empty and the link shows
 * "[unset file name]".
 */
public class TestNgXmlPanel extends BaseMultiSuitePanel {

  /**
   * Creates the panel.
   *
   * @param model the data of the report.
   */
  public TestNgXmlPanel(Model model) {
    super(model);
  }

  @Override
  public String getPrefix() {
    return "test-xml-";
  }

  @Override
  public @Nullable String getHeader(ISuite suite) {
    return suite.getXmlSuite().getFileName();
  }

  @Override
  void writeContent(ISuite suite, XMLStringBuffer xsb) {
    xsb.push("pre");
    xsb.addString(Utils.escapeHtml(suite.getXmlSuite().toXml()));
    xsb.pop("pre");
  }

  @Override
  public String getNavigatorLink(ISuite suite) {
    String fqName = suite.getXmlSuite().getFileName();
    if (fqName == null) {
      fqName = "/[unset file name]";
    }
    return fqName.substring(fqName.lastIndexOf("/") + 1);
  }
}
