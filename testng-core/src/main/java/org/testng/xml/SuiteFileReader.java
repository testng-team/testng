package org.testng.xml;

import java.io.IOException;
import org.testng.TestNGException;
import org.testng.xml.internal.Parser;

/**
 * Reads suite files without running them. A tool can use it to inspect or convert a suite.
 *
 * <p>It reads the same files as a run: XML, and the formats of the {@link ISuiteParser}
 * implementations that {@link java.util.ServiceLoader} finds. For YAML, add the {@code
 * org.testng:testng-yaml} artifact.
 *
 * @since 8.0
 */
public final class SuiteFileReader {

  private SuiteFileReader() {}

  /**
   * Reads a suite file, and each suite file that a {@code <suite-files>} tag names.
   *
   * @param file the path or URI of the suite file
   * @param loadClasses whether to load the classes that the suite files name. With false, these
   *     classes do not have to be on the class path.
   * @return the suite of the file. The suites of the other files are in {@link
   *     XmlSuite#getChildSuites()}.
   * @throws IOException when a suite file does not exist or cannot be opened
   * @throws TestNGException when a suite file is not correct, or when no parser reads its format
   */
  public static XmlSuite read(String file, boolean loadClasses) throws IOException {
    Parser parser = new Parser(file);
    parser.setLoadClasses(loadClasses);
    try {
      return parser.parseToList().get(0);
    } catch (IllegalArgumentException e) {
      // The XML handler throws it for a value that the schema accepts, such as verbose="many".
      throw new TestNGException("Cannot read the suite file " + file + ": " + e.getMessage(), e);
    }
  }
}
