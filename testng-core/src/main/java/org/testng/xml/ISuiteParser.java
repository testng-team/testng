package org.testng.xml;

/**
 * A parser for one kind of suite file. {@code Parser} finds parsers through {@link
 * java.util.ServiceLoader}. It uses the first one that accepts a file. When none accepts it, {@code
 * Parser} uses {@link SuiteXmlParser}.
 */
public interface ISuiteParser extends IFileParser<XmlSuite> {

  /**
   * Tells whether this parser reads the file.
   *
   * @param fileName the path or URI of the suite file
   * @return true when this parser reads the file
   */
  boolean accept(String fileName);
}
