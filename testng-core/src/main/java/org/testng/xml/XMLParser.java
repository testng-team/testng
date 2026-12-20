package org.testng.xml;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import javax.xml.XMLConstants;
import javax.xml.parsers.FactoryConfigurationError;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import org.jspecify.annotations.Nullable;
import org.testng.TestNGException;
import org.testng.log4testng.Logger;
import org.xml.sax.SAXException;
import org.xml.sax.SAXNotRecognizedException;
import org.xml.sax.SAXNotSupportedException;
import org.xml.sax.ext.LexicalHandler;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Reads an XML file with a SAX handler. Each subclass returns its own type of object.
 *
 * <p>For a suite file, it also picks the grammar to validate against, when validation is on. A file
 * that declares a doctype is validated against its DTD. A file without a doctype is validated
 * against the bundled TestNG schema, when it is on the classpath and it compiles.
 *
 * @param <T> the type of the object that the parser returns
 */
public abstract class XMLParser<T> implements IFileParser<T> {

  /** The file name of the TestNG schema. The jar has it next to the DTD. */
  public static final String TESTNG_XSD = "testng-1.1.xsd";

  /** The URL of the published schema. Suite files declare it, and tools fetch it. */
  public static final String HTTPS_TESTNG_XSD_URL = "https://testng.org/" + TESTNG_XSD;

  /**
   * Tells whether the next parse validates against the TestNG DTD. Tests use it to tell "validation
   * is off in this JVM" from "this file is valid". A parse that does not fail cannot tell the two
   * apart.
   */
  static boolean isValidating() {
    return configureValidation(loadSAXParserFactory());
  }

  /**
   * Parses the stream with the handler. Each parse builds its own {@link SAXParser}.
   *
   * <p>A shared parser needs a lock, so each parse in the JVM waits for all the others. The parser
   * resolves entities inside {@code parse}. {@link TestNGContentHandler} can fetch an unknown DTD
   * over HTTP, and a fetch can last until its time-out. A lock would make every other parse wait
   * for that fetch.
   *
   * <p>Building a parser costs little next to reading a suite file. A new parser per parse also
   * reads the validation mode that is in effect at each parse.
   *
   * @param is the stream to read
   * @param dh the handler that receives the SAX events
   * @throws SAXException when the document is not well formed, or when the handler throws
   * @throws IOException when the stream, or an entity that the document names, cannot be read. For
   *     example, a DTD that the handler fetches over the network.
   * @throws TestNGException when no SAX parser can be built
   */
  public void parse(InputStream is, DefaultHandler dh) throws SAXException, IOException {
    SAXParserFactory spf = loadSAXParserFactory();
    if (!validatesAgainstSuiteSchema() || !XmlValidationMode.current().isValidating()) {
      // There is no grammar to choose, so the code below has nothing to do. Every parser that does
      // not read a suite takes this path.
      configureValidation(spf);
      parse(spf, is, dh, false, false);
      return;
    }
    // The document is read into memory, because the grammar must be chosen before the parser is
    // built. JAXP rejects setValidating(true) together with setSchema(...). The parser itself sees
    // the doctype only during the parse. Suite files are small. TestNGContentHandler also reads
    // the DTD into memory.
    //
    // This code closes the stream, because the parser below reads a copy and does not close it.
    // Parser opens a FileInputStream for each suite file and closes none. JarFileUtils deletes the
    // folder it extracted a jar into as soon as the parse returns. On Windows, a file that is still
    // open cannot be deleted.
    byte[] document;
    try (InputStream source = is) {
      document = source.readAllBytes();
    }
    boolean declaresDoctype = XmlPrologue.declaresDoctype(document);
    boolean schemaValidated = configureGrammar(spf, declaresDoctype);
    parse(spf, new ByteArrayInputStream(document), dh, schemaValidated, declaresDoctype);
  }

  private static void parse(
      SAXParserFactory spf,
      InputStream is,
      DefaultHandler dh,
      boolean schemaValidated,
      boolean declaresDoctype)
      throws SAXException, IOException {
    SAXParser parser;
    try {
      parser = spf.newSAXParser();
    } catch (ParserConfigurationException | SAXException e) {
      Logger.getLogger(XMLParser.class).error(e.getMessage(), e);
      throw new TestNGException("No SAXParser could be configured to read suite files.", e);
    }
    registerLexicalHandler(parser, dh);
    if (dh instanceof TestNGContentHandler) {
      TestNGContentHandler handler = (TestNGContentHandler) dh;
      handler.setSchemaValidated(schemaValidated);
      if (declaresDoctype) {
        // This only ever confirms a doctype. The scan answers "no doctype" for input it cannot
        // read, so false means "none found", not "none there".
        handler.doctypeDeclared();
      }
    }
    parser.parse(is, dh);
  }

  /**
   * Tells whether to validate a document with no doctype against the TestNG suite schema.
   *
   * <p>This class returns false. In TestNG, only {@link SuiteXmlParser} returns true. Other
   * subclasses read other documents. For example, a test helper reads JUnit reports, whose root is
   * {@code <testsuite>}. Such a document would fail against {@code testng-1.1.xsd}, which is not
   * its grammar.
   *
   * @return true to validate a document with no doctype against the suite schema
   */
  protected boolean validatesAgainstSuiteSchema() {
    return false;
  }

  /**
   * Sets the grammar for the parser. Returns true when the grammar is the schema, and false for the
   * DTD or for no grammar.
   *
   * <p>A suite with a doctype is validated against its DTD. That includes a doctype whose internal
   * subset declares entities but not {@code <suite>}. A DTD-validating parser rejects such a file,
   * and the schema would not see the fault. A suite with no doctype gets the bundled schema, when
   * it is on the classpath and it compiles.
   */
  private static boolean configureGrammar(SAXParserFactory spf, boolean declaresDoctype) {
    if (declaresDoctype) {
      configureValidation(spf);
      return false;
    }
    if (BundledSchema.INSTANCE == null) {
      return false;
    }
    // Schema validation needs namespaces, even for a schema without one. This is safe here but not
    // on the DTD path. With no DTD, an xmlns attribute is not an error for being undeclared.
    spf.setNamespaceAware(true);
    spf.setSchema(BundledSchema.INSTANCE);
    return true;
  }

  /**
   * The bundled schema. It is compiled once, the first time a suite without a doctype is read with
   * validation on.
   *
   * <p>The schema comes from the classpath, not from {@code xsi:noNamespaceSchemaLocation} in the
   * document. A parse must not need to reach testng.org. It also must not fetch a grammar from a
   * URL that a suite file names. The entity resolver loads the TestNG DTD from the classpath for
   * the same reasons. IDEs and other validators still read the declaration in the document.
   *
   * <p>When the schema is missing or does not compile, this class logs a warning. Suites without a
   * doctype are then not validated, but they still run. So a repackaged jar without the file still
   * works.
   */
  private static final class BundledSchema {
    private static final @Nullable Schema INSTANCE = compile();

    private static @Nullable Schema compile() {
      URL url = XMLParser.class.getClassLoader().getResource(TESTNG_XSD);
      if (url == null) {
        Logger.getLogger(XMLParser.class)
            .warn(
                TESTNG_XSD
                    + " is not on the classpath; suites without a doctype are not validated.");
        return null;
      }
      try {
        return SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI)
            .newSchema(new StreamSource(url.toExternalForm()));
      } catch (SAXException e) {
        Logger.getLogger(XMLParser.class).warn(TESTNG_XSD + " does not compile: " + e);
        return null;
      }
    }
  }

  /**
   * Registers the handler as the lexical handler, so that it sees the doctype declaration.
   *
   * <p>{@code SAXParser.parse(InputStream, DefaultHandler)} sets the content, error, DTD and entity
   * handlers. It does not set the lexical handler, which needs a property. Without it, the parser
   * never calls {@code startDTD}, and the handler does not see a doctype with only an internal
   * subset.
   */
  private static void registerLexicalHandler(SAXParser parser, DefaultHandler dh) {
    if (!(dh instanceof LexicalHandler)) {
      return;
    }
    try {
      parser.setProperty("http://xml.org/sax/properties/lexical-handler", dh);
    } catch (SAXNotRecognizedException | SAXNotSupportedException e) {
      // SAX does not require this property. For a suite read with validation on, the prologue scan
      // has already looked for a doctype. When it found one, the handler hears of it before the
      // parse. That includes a doctype with only an internal subset. startDTD does not report it
      // here, and resolveEntity reports it only
      // for an external entity. So the parse goes on.
      Logger.getLogger(XMLParser.class)
          .warn("The XML parser in use does not report doctype declarations: " + e);
    }
  }

  /**
   * Sets DTD validation on the factory for the current validation mode. Returns true when the
   * parsers that the factory builds validate. It reads the mode at each call, so a later change to
   * {@code testng.xml.validation} takes effect.
   */
  private static boolean configureValidation(SAXParserFactory spf) {
    // Namespace awareness stays off. DTD validation does not need it, and suite files have no
    // namespace. With it on, an unbound prefix is fatal and an xmlns attribute is a validity error.
    // Neither of these is a fault in a suite.
    boolean validating = XmlValidationMode.current().isValidating() && supportsValidation(spf);
    spf.setValidating(validating);
    return validating;
  }

  /**
   * Loads a {@code SAXParserFactory} with {@code SAXParserFactory.newInstance()}.
   *
   * @return a new factory
   * @throws TestNGException when no {@code SAXParserFactory} can be loaded
   */
  private static SAXParserFactory loadSAXParserFactory() {

    try {
      return SAXParserFactory.newInstance();
    } catch (FactoryConfigurationError fcerr) {
      throw new TestNGException(
          "Cannot initialize a SAXParserFactory. Root cause: " + fcerr.getMessage(), fcerr);
    }
  }

  /**
   * Tells whether the factory supports DTD validation.
   *
   * <p>The feature name is a name, not a URL to fetch, so it keeps its {@code http} scheme. With
   * {@code https}, every conforming parser throws {@code SAXNotRecognizedException}. Validation is
   * then off, with only a warning in the log.
   */
  private static boolean supportsValidation(SAXParserFactory spf) {
    try {
      // This code ignores the value. The feature tells whether validation is on now, not whether
      // the parser supports it. The Xerces of the JDK returns false until setValidating(true) is
      // called, and this code runs before that call. Returning the value would turn validation off
      // on a parser that supports it.
      //
      // The exception tells whether the parser supports it. SAXNotRecognizedException means the
      // feature name is unknown. SAXNotSupportedException means the parser knows it but cannot
      // use it.
      spf.getFeature("http://xml.org/sax/features/validation");
      return true;
    } catch (Exception ex) {
      Logger.getLogger(XMLParser.class)
          .warn("The XML parser in use does not support DTD validation: " + ex);
      return false;
    }
  }
}
