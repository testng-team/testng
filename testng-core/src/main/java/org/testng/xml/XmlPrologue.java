package org.testng.xml;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Tells whether a suite file declares a doctype, by reading the part before its root element.
 *
 * <p>The parser must be set up before it is built. JAXP rejects {@code setValidating(true)}
 * together with {@code setSchema(...)}. The parser sees a doctype only during the parse. So this
 * class finds the doctype first, and {@code XMLParser} chooses the grammar from the answer.
 *
 * <p>This class reads the file with an XML parser, not with a text search. {@code <!DOCTYPE} inside
 * a comment is not a declaration, and some suite files have such comments. A text search finds them
 * by mistake. A scanner written by hand must know about comments, processing instructions and every
 * encoding of a document. The XML parser stops at the first {@code DTD} or {@code START_ELEMENT}
 * event, so it reads only the prologue.
 */
final class XmlPrologue {

  private XmlPrologue() {}

  /**
   * Tells whether a {@code <!DOCTYPE} declaration comes before the root element.
   *
   * <p>For input that is not well formed, this method returns false and does not throw. It runs
   * before the parse. The parser then rejects the document with a message that names the line and
   * the column.
   */
  static boolean declaresDoctype(byte[] document) {
    try {
      // The reader is not closed. It reads a byte array, so it holds nothing to release.
      XMLStreamReader reader =
          newFactory().createXMLStreamReader(new ByteArrayInputStream(document));
      while (reader.hasNext()) {
        int event = reader.next();
        if (event == XMLStreamConstants.DTD) {
          return true;
        }
        if (event == XMLStreamConstants.START_ELEMENT) {
          return false;
        }
      }
      return false;
    } catch (XMLStreamException e) {
      return false;
    }
  }

  /**
   * Builds a new factory for each call, as {@code XMLParser} builds a SAX parser for each parse. A
   * factory need not be thread-safe, and suite files can be read at the same time.
   *
   * <p>{@code SUPPORT_DTD} stays on. With it off, the reader does not report the {@code DTD} event
   * that this class looks for.
   *
   * <p>The resolver answers every external reference with an empty document, so the reader opens no
   * file and no connection. {@code IS_SUPPORTING_EXTERNAL_ENTITIES} is not enough: with it off, the
   * reader of the JDK still fetches the external DTD, and that fetch has no time-out. Only the
   * declaration matters here. The parse that follows has its own resolver for the DTD.
   */
  private static XMLInputFactory newFactory() {
    XMLInputFactory factory = XMLInputFactory.newFactory();
    factory.setProperty(XMLInputFactory.SUPPORT_DTD, true);
    factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
    factory.setProperty(XMLInputFactory.IS_VALIDATING, false);
    factory.setXMLResolver(
        (publicId, systemId, baseUri, namespace) -> InputStream.nullInputStream());
    return factory;
  }
}
