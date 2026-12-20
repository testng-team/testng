package org.testng.reporters.jq;

import java.util.List;
import org.testng.ISuite;

/**
 * The base class of the panels of the HTML report. It holds the data of the report, and short names
 * for some HTML elements and attributes.
 */
public abstract class BasePanel implements IPanel {
  /** The name of the class attribute. */
  public static final String C = "class";

  /** The name of the div element. */
  public static final String D = "div";

  /** The name of the span element. */
  public static final String S = "span";

  /** The name of the button element. */
  public static final String B = "button";

  /** The name of the id attribute. */
  public static final String I = "id";

  private final Model m_model;

  /**
   * Creates the panel.
   *
   * @param model the data of the report.
   */
  public BasePanel(Model model) {
    m_model = model;
  }

  /**
   * Returns the data of the report.
   *
   * @return the model.
   */
  protected Model getModel() {
    return m_model;
  }

  /**
   * Returns the suites of the run.
   *
   * @return the suites that the model holds.
   */
  protected List<ISuite> getSuites() {
    return getModel().getSuites();
  }

  /**
   * Returns a number followed by a noun, for example "1 suite" or "2 suites". The noun is plural
   * when the number is 0 or more than 1. A noun that ends in "s" gets "es", and another noun gets
   * "s".
   *
   * @param count the number.
   * @param singular the noun in its singular form.
   * @return the number, a space and the noun.
   */
  protected static String pluralize(int count, String singular) {
    return count
        + " "
        + (count == 0 || count > 1
            ? (singular.endsWith("s") ? singular + "es" : singular + "s")
            : singular);
  }

  /**
   * Returns a name for a suite that the report can use in a CSS class or an id. It replaces each
   * character that is not an ASCII letter or digit with "_". So two different suite names can give
   * the same result.
   *
   * @param suite the suite.
   * @return the name.
   */
  protected static String suiteToTag(ISuite suite) {
    return suite.getName().replaceAll("[^A-Za-z0-9]", "_");
  }
}
