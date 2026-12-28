package org.testng.xml;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.testng.TestNGException;
import org.testng.xml.internal.Parser;
import org.xml.sax.SAXException;

/**
 * Reads a TestNG suite XML file into an {@link XmlSuite}. It accepts a path that ends in {@code
 * .xml} and has the {@code file:} scheme or no scheme. It also accepts such a path that {@link
 * java.net.URI} cannot read.
 */
public class SuiteXmlParser extends XMLParser<XmlSuite> implements ISuiteParser {

  @Override
  public XmlSuite parse(
      String currentFile, @Nullable InputStream inputStream, boolean loadClasses) {
    TestNGContentHandler contentHandler = new TestNGContentHandler(currentFile, loadClasses);

    try {
      // The interface allows null for the parsers that read a source of their own. Parser uses
      // this parser when no registered parser accepts a file. For a path that is not a file, the
      // stream is null and this call throws.
      parse(
          Objects.requireNonNull(inputStream, "a file: suite is read from an open stream"),
          contentHandler);

      XmlSuite suite = contentHandler.getSuite();
      if (suite == null) {
        throw new TestNGException("The file " + currentFile + " has no <suite> element");
      }
      return suite;
    } catch (SAXException | IOException e) {
      throw new TestNGException(e);
    }
  }

  /** Returns true, because this parser reads suite files, and the suite schema is for them. */
  @Override
  protected boolean validatesAgainstSuiteSchema() {
    return true;
  }

  @Override
  public boolean accept(String fileName) {
    return Parser.hasFileScheme(fileName) && fileName.endsWith(".xml");
  }
}
