package org.testng.xml;

/**
 * A parser for one kind of suite file. {@code Parser} finds parsers through {@link
 * java.util.ServiceLoader}. It uses the first one that accepts a file. When none accepts it, {@code
 * Parser} uses {@link SuiteXmlParser}.
 *
 * <p>A parser can read a URI with its own scheme, such as {@code db:/suite}. The scheme needs at
 * least two letters. On every operating system, a text that starts with one letter, a colon and a
 * slash or a backslash, such as {@code C:/suite.xml}, is a Windows path and not a URI: {@code
 * Parser} opens this file itself before it calls {@link #parse}, also when the parser accepts the
 * text.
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
