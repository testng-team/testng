package org.testng.reporters.jq;

import org.jspecify.annotations.Nullable;
import org.testng.ISuite;

/** A panel that the navigator of the HTML report links to. */
public interface INavigatorPanel extends IPanel {
  /**
   * Returns the name of the part of this panel for a suite. The navigator link uses it in its
   * {@code panel-name} attribute.
   *
   * @param suite the suite.
   * @return the name.
   */
  String getPanelName(ISuite suite);

  /**
   * Returns the text of the navigator link to the part of this panel for a suite.
   *
   * @param suite the suite.
   * @return the text.
   */
  String getNavigatorLink(ISuite suite);

  /** @return the CSS class to style the navigator link with, or {@code null} for none. */
  @Nullable
  String getClassName();

  /**
   * Returns the start of the panel names of this panel. {@link BaseMultiSuitePanel#getPanelName}
   * uses it.
   *
   * @return the start of the names.
   */
  String getPrefix();
}
