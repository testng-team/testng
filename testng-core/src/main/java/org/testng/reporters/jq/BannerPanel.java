package org.testng.reporters.jq;

import org.testng.reporters.XMLStringBuffer;

/**
 * The panel at the top of the HTML report. It shows the title, a button that changes the theme, the
 * number of suites, and the number of failed tests when there are any.
 */
public class BannerPanel extends BasePanel {

  /**
   * Creates the panel.
   *
   * @param model the data of the report.
   */
  public BannerPanel(Model model) {
    super(model);
  }

  @Override
  public void generate(XMLStringBuffer xsb) {
    xsb.push(D, C, "top-banner-root");
    xsb.addRequired(S, "Test results", C, "top-banner-title-font");
    xsb.addRequired(B, "Switch Retro Theme", I, "button", C, "button");
    xsb.addEmptyElement("br");
    int failedCount = getModel().getAllFailedResults().size();
    String testResult = failedCount > 0 ? ", " + pluralize(failedCount, "failed test") : "";
    String subTitle = pluralize(getModel().getSuites().size(), "suite") + testResult;
    xsb.addRequired(S, subTitle, C, "top-banner-font-1");
    xsb.pop(D);
  }
}
