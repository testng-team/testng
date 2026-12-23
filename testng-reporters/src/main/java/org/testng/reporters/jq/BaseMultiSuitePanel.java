package org.testng.reporters.jq;

import org.jspecify.annotations.Nullable;
import org.testng.ISuite;
import org.testng.reporters.XMLStringBuffer;

/**
 * A panel of the HTML report that has one part for each suite. Each part has a header and the
 * content that {@link #writeContent} writes.
 */
public abstract class BaseMultiSuitePanel extends BasePanel implements INavigatorPanel {

  abstract @Nullable String getHeader(ISuite suite);

  /**
   * Writes the content of this panel for one suite into {@code content}. It must close each tag
   * that it opens. Neither {@link XMLStringBuffer#addBuffer} nor {@link XMLStringBuffer#toXML()}
   * closes a tag that is still open.
   *
   * @param suite the suite to write.
   * @param content a buffer of its own. It starts at the indentation that the report has reached.
   */
  abstract void writeContent(ISuite suite, XMLStringBuffer content);

  /**
   * Returns the content of this panel for one suite, as a String.
   *
   * <p>The report does not use this method. It holds the whole panel in memory as one String, even
   * when the buffer keeps its content in a temporary file. For a large run, that can use up the
   * heap. See GITHUB-2334. {@link #generate} copies the buffer into the report instead. The method
   * is public, so it stays for other callers.
   *
   * <p>The method is final, so a subclass that overrides it does not compile. Such an override
   * would not change the report, because {@link #generate} does not call this method. A subclass in
   * this package overrides {@link #writeContent} instead. That method is package-private.
   *
   * @param suite the suite to write.
   * @param xsb the buffer of the report. The content starts at its current indentation.
   * @return the content.
   */
  public final String getContent(ISuite suite, XMLStringBuffer xsb) {
    return contentOf(suite, xsb).toXML();
  }

  /**
   * Writes the content of this panel for one suite into a new buffer. The buffer starts at the
   * indentation that the report has reached.
   */
  private XMLStringBuffer contentOf(ISuite suite, XMLStringBuffer main) {
    XMLStringBuffer content = new XMLStringBuffer(main.getCurrentIndent());
    writeContent(suite, content);
    return content;
  }

  /**
   * Creates the panel.
   *
   * @param model the data of the report.
   */
  public BaseMultiSuitePanel(Model model) {
    super(model);
  }

  @Override
  public void generate(XMLStringBuffer xsb) {
    for (ISuite s : getSuites()) {
      xsb.push(D, C, "panel", "panel-name", getPanelName(s));
      xsb.push(D, C, "main-panel-header rounded-window-top");
      xsb.addOptional(S, getHeader(s), C, "header-content");
      xsb.pop(D);

      xsb.push(D, C, "main-panel-content rounded-window-bottom");
      xsb.addBuffer(contentOf(s, xsb));
      xsb.pop(D);

      xsb.pop(D);
    }
  }

  @Override
  public @Nullable String getClassName() {
    return null;
  }

  @Override
  public String getPanelName(ISuite suite) {
    return getPrefix() + suiteToTag(suite);
  }
}
