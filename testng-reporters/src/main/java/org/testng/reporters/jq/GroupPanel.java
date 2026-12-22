package org.testng.reporters.jq;

import java.util.Comparator;
import java.util.List;
import org.testng.ISuite;
import org.testng.reporters.XMLStringBuffer;

/**
 * The panel that lists the groups of each suite, and the methods in each group. {@link
 * Model#getGroups(String)} and {@link Model#getMethodsInGroup(ISuite, String)} decide what it
 * lists, so a suite lists only its own methods.
 */
public class GroupPanel extends BaseMultiSuitePanel {
  /**
   * Creates the panel.
   *
   * @param model the data of the report.
   */
  public GroupPanel(Model model) {
    super(model);
  }

  @Override
  public String getPrefix() {
    return "group-";
  }

  @Override
  public String getHeader(ISuite suite) {
    return "Groups for " + suite.getName();
  }

  @Override
  void writeContent(ISuite suite, XMLStringBuffer xsb) {
    List<String> sortedGroups = getModel().getGroups(suite.getName());
    sortedGroups.sort(Comparator.naturalOrder());
    for (String group : sortedGroups) {
      xsb.push(D, C, "test-group");
      xsb.addRequired(S, group, C, "test-group-name");
      xsb.addEmptyElement("br");
      List<String> sortedMethods = getModel().getMethodsInGroup(suite, group);
      for (String method : sortedMethods) {
        xsb.push(D, C, "method-in-group");
        xsb.addRequired(S, method, C, "method-in-group-name");
        xsb.addEmptyElement("br");
        xsb.pop(D);
      }
      xsb.pop(D);
    }
  }

  @Override
  public String getNavigatorLink(ISuite suite) {
    return pluralize(getModel().getGroups(suite.getName()).size(), "group");
  }
}
