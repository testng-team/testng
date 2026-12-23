package org.testng.reporters.jq;

import org.testng.ISuite;
import org.testng.reporters.XMLStringBuffer;
import org.testng.xml.XmlTest;

/**
 * The panel that lists the {@code <test>} tags of each suite. Each entry gives the size of {@link
 * org.testng.xml.XmlTest#getXmlClasses()}.
 */
public class TestPanel extends BaseMultiSuitePanel {

  /**
   * Creates the panel.
   *
   * @param model the data of the report.
   */
  public TestPanel(Model model) {
    super(model);
  }

  @Override
  public String getPrefix() {
    return "testlist-";
  }

  @Override
  public String getHeader(ISuite suite) {
    return "Tests for " + suite.getName();
  }

  @Override
  void writeContent(ISuite suite, XMLStringBuffer xsb) {

    xsb.push("ul");
    for (XmlTest test : suite.getXmlSuite().getTests()) {
      xsb.push("li");
      int count = test.getXmlClasses().size();
      String name = test.getName() + " (" + pluralize(count, "class") + ")";
      xsb.addRequired(S, name, C, "test-name");
      xsb.pop("li");
    }
    xsb.pop("ul");
  }

  @Override
  public String getNavigatorLink(ISuite suite) {
    return pluralize(suite.getXmlSuite().getTests().size(), "test");
  }

  @Override
  public String getClassName() {
    return "test-stats";
  }
}
