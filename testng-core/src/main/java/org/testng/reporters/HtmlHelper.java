package org.testng.reporters;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.testng.internal.Utils;

/** Helper methods for the style sheets of the HTML reports. */
public class HtmlHelper {
  private static final String CSS_FILE_NAME = "testng.css";
  private static final String MY_CSS_FILE_NAME = "my-testng.css";

  /**
   * Tells the browser the charset that {@link Utils} writes the reports in. In a page without a
   * {@code <head>} tag, it goes first.
   */
  static final String CHARSET = "<meta charset=\"UTF-8\">\n";

  /**
   * Returns the HTML {@code <link>} tags for the style sheets in the parent directory.
   *
   * @return the same text as {@code getCssString("..")}.
   */
  public static String getCssString() {
    return getCssString("..");
  }

  /**
   * Returns two HTML {@code <link>} tags. One is for {@code testng.css}, and one is for {@code
   * my-testng.css}. Both files are in the given directory.
   *
   * @param directory the path of the directory, as the link uses it.
   * @return the tags, each on its own line.
   */
  public static String getCssString(String directory) {
    return "<link href=\""
        + directory
        + "/"
        + CSS_FILE_NAME
        + "\" rel=\"stylesheet\" type=\"text/css\" />\n"
        + "<link href=\""
        + directory
        + "/"
        + MY_CSS_FILE_NAME
        + "\" rel=\"stylesheet\" type=\"text/css\" />\n";
  }

  /**
   * Copies {@code testng.css} from the class path to the output directory, when the output
   * directory does not have that file. When {@code testng.css} is not on the class path, it logs an
   * error and copies nothing. It does not write {@code my-testng.css}.
   *
   * @param outputDirectory the output directory.
   * @throws IOException when an error occurs while TestNG reads or writes the file.
   */
  public static void generateStylesheet(String outputDirectory) throws IOException {
    Path stylesheetFile = Path.of(outputDirectory, CSS_FILE_NAME);
    if (!Files.exists(stylesheetFile)) {
      Utils.writeResourceToFile(stylesheetFile, CSS_FILE_NAME, TestHTMLReporter.class);
    }
  }
}
