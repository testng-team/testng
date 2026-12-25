package org.testng.xml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static test.SimpleBaseTest.getPathToResource;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import org.jspecify.annotations.Nullable;
import org.testng.SkipException;
import org.testng.TestNGException;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.testng.internal.RuntimeBehavior;
import org.testng.xml.internal.Parser;
import org.xml.sax.InputSource;
import org.xml.sax.SAXParseException;

/**
 * Proves that DTD validation is actually wired into the parser.
 *
 * <p>Validation was silently dead: {@code XMLParser} probed the SAX validation feature under an
 * {@code https} identifier, no parser recognized it, and {@code setValidating(true)} was never
 * reached. A test asserting only that valid files parse would have passed throughout, so the check
 * that matters is that an <em>invalid</em> file is rejected.
 *
 * <p>The halves of the wiring are asserted separately on purpose. Whether {@code XMLParser}
 * validates is read back directly rather than inferred from a parse: inferring it made this test
 * fail intermittently across the CI matrix, because "no error was reported" and "validation is not
 * enabled" look identical from the outside. How a violation is <em>reported</em> is then exercised
 * through a parser this test configures, which isolates the reporting from the configuration. Since
 * neither of those goes through {@link SuiteXmlParser}, one test walks the whole path users take.
 */
public class XmlValidationTest {

  private static final String INVALID_SUITE = "xml/validation/wrong-element-order.xml";
  private static final String VALID_SUITE = "xml/goodWithDoctype.xml";
  private static final String INTERNAL_SUBSET_SUITE = "xml/validation/internal-subset-only.xml";
  private static final String SCHEMA_DECLARED_INVALID_SUITE =
      "xml/validation/schema-declared-wrong-element-order.xml";

  private @Nullable String previousMode;

  @BeforeMethod
  public void rememberValidationMode() {
    previousMode = System.getProperty(RuntimeBehavior.XML_VALIDATION_MODE);
  }

  /**
   * Restores rather than clears: the property is global, so clearing it unconditionally would
   * discard a value the JVM was started with -- the build forwards every {@code testng.*} property
   * into the test JVM -- and leak into the rest of the suite.
   */
  @AfterMethod(alwaysRun = true)
  public void restoreValidationMode() {
    if (previousMode == null) {
      System.clearProperty(RuntimeBehavior.XML_VALIDATION_MODE);
    } else {
      System.setProperty(RuntimeBehavior.XML_VALIDATION_MODE, previousMode);
    }
  }

  /**
   * The wiring that was broken. Asserted directly instead of through a parse, so that a JVM which
   * cannot validate says so rather than looking like a suite file that happens to be valid.
   */
  @Test
  public void theParserValidatesSuiteFilesByDefault() {
    if (XmlValidationMode.current() == XmlValidationMode.OFF) {
      throw new SkipException(
          "the JVM is configured with -D"
              + RuntimeBehavior.XML_VALIDATION_MODE
              + "=off, which is a supported way to run the suite");
    }

    assertThat(XMLParser.isValidating())
        .as(
            "the SAXParser must validate; if this fails, the JAXP implementation on the"
                + " classpath does not support DTD validation")
        .isTrue();
  }

  /** Turning validation off must actually reach the parser, not only the reporting. */
  @Test
  public void offModeStopsTheParserFromValidating() {
    System.setProperty(RuntimeBehavior.XML_VALIDATION_MODE, "off");

    assertThat(XMLParser.isValidating()).isFalse();
  }

  @Test
  public void strictModeRejectsASuiteThatViolatesTheDtd() {
    System.setProperty(RuntimeBehavior.XML_VALIDATION_MODE, "strict");

    assertThatThrownBy(() -> parseValidating(INVALID_SUITE)).isInstanceOf(SAXParseException.class);
  }

  /**
   * The same rejection, but through {@link SuiteXmlParser} rather than through a parser this test
   * configures.
   *
   * <p>{@link #strictModeRejectsASuiteThatViolatesTheDtd()} calls {@code setValidating(true)}
   * itself, so it proves that a violation is reported but says nothing about whether the mode ever
   * reaches a parser. Only {@link XMLParser#parse} reads {@link XmlValidationMode} and configures
   * the factory from it, and that is the path users take. Without this test, breaking that wiring
   * would leave the whole class green.
   */
  @Test
  public void theSuiteParserReportsAViolationInStrictMode() throws Exception {
    System.setProperty(RuntimeBehavior.XML_VALIDATION_MODE, "strict");

    try (InputStream stream = Files.newInputStream(Paths.get(getPathToResource(INVALID_SUITE)))) {
      assertThatThrownBy(() -> new SuiteXmlParser().parse(INVALID_SUITE, stream, false))
          .isInstanceOf(TestNGException.class)
          .hasRootCauseInstanceOf(SAXParseException.class);
    }
  }

  /**
   * A suite that declares a schema instead of a doctype must be validated against it.
   *
   * <p>Nothing validated such a file: {@code error()} returned early unless a doctype had been
   * seen, and {@code XMLParser} configured {@code setValidating(true)}, which is DTD validation, so
   * a document carrying no DTD had no grammar to violate. Both halves have to be fixed for this to
   * pass, and neither shows up in any other test -- the corpus is 99 doctypes out of 101 files.
   */
  @Test
  public void theSuiteParserReportsAViolationOfADeclaredSchema() {
    System.setProperty(RuntimeBehavior.XML_VALIDATION_MODE, "strict");

    assertThatThrownBy(() -> SuiteCorpus.parseFile(SCHEMA_DECLARED_INVALID_SUITE))
        .isInstanceOf(TestNGException.class)
        .hasRootCauseInstanceOf(SAXParseException.class);
  }

  /**
   * The schema TestNG validates against is the one it ships, not the one the suite file names.
   *
   * <p>The declaration is a hint for other tools -- IDEs and standalone validators read it -- and
   * following it would mean a parse depends on reaching a host, and that any suite file could point
   * the validator at a grammar of its choosing. The DTD path settled this years ago by resolving
   * from the classpath; this pins the same property for schemas, using an address nothing can
   * serve.
   */
  @Test
  public void theBundledSchemaIsUsedRatherThanTheOneTheSuiteNames() {
    System.setProperty(RuntimeBehavior.XML_VALIDATION_MODE, "strict");
    String xml =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<suite xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"\n"
            + "       xsi:noNamespaceSchemaLocation=\"http://127.0.0.1:1/unreachable.xsd\"\n"
            + "       name=\"UnreachableSchema\">\n"
            // <groups> may only be the first child of <suite>.
            + "  <parameter name=\"before\" value=\"groups\"/>\n"
            + "  <groups><run><include name=\"included\"/></run></groups>\n"
            + "</suite>\n";

    assertThatThrownBy(() -> SuiteCorpus.parseString("unreachable-schema.xml", xml))
        .as(
            "the violation must be found against the bundled schema, without fetching the named one")
        .isInstanceOf(TestNGException.class)
        .hasRootCauseInstanceOf(SAXParseException.class);
  }

  /**
   * Validating against a schema requires a namespace-aware parser, and that widens what counts as
   * malformed: an undeclared prefix is now an error where it used to be read as part of the name. A
   * suite that declares a doctype is unaffected, since that path stays as it was.
   *
   * <p>Characterization rather than a requirement -- the behaviour is a consequence of the schema
   * being wired in, not something aimed for. It is pinned because it is the one way a file that
   * used to parse can stop parsing, so it needs to be visible, and because {@code
   * testng.xml.validation=off} is the way out.
   */
  @Test
  public void anUndeclaredPrefixIsRejectedOnlyWhereTheSchemaApplies() {
    String suite =
        "<suite name=\"UndeclaredPrefix\">\n"
            + "  <test name=\"t\" foo:bar=\"x\"><classes><class name=\"C\"/></classes></test>\n"
            + "</suite>\n";
    String withDoctype =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<!DOCTYPE suite SYSTEM \"https://testng.org/testng-1.1.dtd\">\n"
            + suite;
    String withoutDoctype = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" + suite;

    System.setProperty(RuntimeBehavior.XML_VALIDATION_MODE, "warn");
    assertThatCode(() -> SuiteCorpus.parseString("with-doctype.xml", withDoctype))
        .as("the DTD path is not namespace aware, so it reads foo:bar as a plain attribute name")
        .doesNotThrowAnyException();
    assertThatThrownBy(() -> SuiteCorpus.parseString("no-doctype.xml", withoutDoctype))
        .as("the schema path is namespace aware, so an unbound prefix is malformed")
        .isInstanceOf(TestNGException.class);

    System.setProperty(RuntimeBehavior.XML_VALIDATION_MODE, "off");
    assertThatCode(() -> SuiteCorpus.parseString("no-doctype.xml", withoutDoctype))
        .as("turning validation off restores the previous behaviour")
        .doesNotThrowAnyException();
  }

  @Test
  public void strictModeAcceptsAValidSuite() {
    System.setProperty(RuntimeBehavior.XML_VALIDATION_MODE, "strict");

    assertThatCode(() -> assertThat(parseValidating(VALID_SUITE).getName()).isEqualTo("GitHub809"))
        .doesNotThrowAnyException();
  }

  @Test
  public void warnModeAcceptsASuiteThatViolatesTheDtd() {
    System.setProperty(RuntimeBehavior.XML_VALIDATION_MODE, "warn");

    assertThatCode(
            () ->
                assertThat(parseValidating(INVALID_SUITE).getName()).isEqualTo("WrongElementOrder"))
        .doesNotThrowAnyException();
  }

  /**
   * A violation must be reported even when the DTD is not the copy TestNG substitutes for its own
   * doctype URLs -- an air-gapped or mirrored setup ships the DTD next to the suite. Reporting used
   * to be gated on "TestNG provided the DTD", so those users got no validation at all, even under
   * strict.
   *
   * <p>Written to a temporary directory rather than checked in, so that the DTD used here cannot
   * drift from the one TestNG ships.
   */
  @Test
  public void strictModeAlsoRejectsWhenTheSuitePointsAtItsOwnDtd() throws Exception {
    System.setProperty(RuntimeBehavior.XML_VALIDATION_MODE, "strict");
    Path directory = Files.createTempDirectory("testng-local-dtd");
    Path dtd = directory.resolve(Parser.TESTNG_DTD);
    Path suite = directory.resolve("local-dtd-wrong-order.xml");
    // The cleanup is a resource so that a failure to delete is reported as suppressed on a test
    // failure instead of replacing it, and only propagates on its own when the test passed.
    try (AutoCloseable cleanup = () -> deleteAll(suite, dtd, directory)) {
      try (InputStream shipped =
          getClass().getClassLoader().getResourceAsStream(Parser.TESTNG_DTD)) {
        Files.copy(Objects.requireNonNull(shipped, "the DTD must be on the classpath"), dtd);
      }
      Files.write(
          suite,
          ("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                  + "<!DOCTYPE suite SYSTEM \""
                  + Parser.TESTNG_DTD
                  + "\">\n"
                  // <groups> may only be the first child of <suite>.
                  + "<suite name=\"LocalDtdWrongOrder\">\n"
                  + "  <parameter name=\"before\" value=\"groups\"/>\n"
                  + "  <groups><run><include name=\"included\"/></run></groups>\n"
                  + "</suite>\n")
              .getBytes(StandardCharsets.UTF_8));

      assertThatThrownBy(() -> parseValidating(suite)).isInstanceOf(SAXParseException.class);
    }
  }

  /** Only the local DTD gives a name to this suite, so the parse fails when another DTD is used. */
  @Test
  public void aLocalDtdIsUsedWhenItsDirectoryHasSpecialCharacters() throws Exception {
    Path directory =
        Files.createTempDirectory(
            Files.createDirectories(Path.of("build")), "testng+local dtd 100% #1");
    Path dtd = directory.resolve("local.dtd");
    try (AutoCloseable cleanup = () -> deleteAll(dtd, directory)) {
      Files.writeString(
          dtd,
          "<!ELEMENT suite (test)>\n"
              + "<!ATTLIST suite name CDATA \"named by the local DTD\">\n"
              + "<!ELEMENT test EMPTY>\n"
              + "<!ATTLIST test name CDATA #REQUIRED>\n");
      URI relative = Path.of("").toUri().relativize(dtd.toUri());
      for (String systemId : List.of(dtd.toUri().toString(), "file:" + relative)) {
        String suite =
            "<!DOCTYPE suite SYSTEM \""
                + systemId
                + "\">\n"
                + "<suite><test name=\"test\"/></suite>";

        XmlSuite parsed =
            new SuiteXmlParser()
                .parse(
                    "suite.xml",
                    new ByteArrayInputStream(suite.getBytes(StandardCharsets.UTF_8)),
                    false);

        assertThat(parsed.getName()).as(systemId).isEqualTo("named by the local DTD");
      }
    }
  }

  @Test
  public void aDtdOnANetworkShareNeedsTheOption() {
    List<String> systemIds = new ArrayList<>();
    // A Windows network path with escapes. On the other systems, it is only an odd file name.
    systemIds.add("file:%5C%5C127.0.0.1%5Cmissing%5Csuite.dtd");
    if (File.separatorChar == '\\') {
      // On the other systems, these are not the URLs of a network share.
      systemIds.add("file://127.0.0.1/missing/suite.dtd");
      systemIds.add("file:////127.0.0.1/missing/suite.dtd");
      // The XML parser makes a file: URL of it.
      systemIds.add("\\\\127.0.0.1\\missing\\suite.dtd");
    }
    for (String systemId : systemIds) {
      String suite =
          "<!DOCTYPE suite SYSTEM \""
              + systemId
              + "\"><suite name=\"s\"><test name=\"t\"/></suite>";

      assertThatThrownBy(() -> parse(suite))
          .as(systemId)
          .hasStackTraceContaining(RuntimeBehavior.TESTNG_USE_UNSECURED_URL);

      System.setProperty(RuntimeBehavior.TESTNG_USE_UNSECURED_URL, "true");
      try {
        // The file does not exist, so TestNG uses its own DTD.
        assertThat(parse(suite).getName()).as(systemId).isEqualTo("s");
      } finally {
        System.clearProperty(RuntimeBehavior.TESTNG_USE_UNSECURED_URL);
      }
    }
  }

  /** The port is closed, so a request would fail differently. */
  @Test
  public void aDtdWithoutHttpsNeedsTheOption() {
    for (String systemId :
        List.of(
            "http://127.0.0.1:1/suite.dtd",
            // The scheme of a URL has no case.
            "HTTP://127.0.0.1:1/suite.dtd",
            "ftp://127.0.0.1:1/suite.dtd",
            "jar:http://127.0.0.1:1/suite.jar!/suite.dtd",
            "jar:file:%5C%5C127.0.0.1%5Cmissing%5Csuite.jar!/suite.dtd",
            "jar:file://127.0.0.1/missing/suite.jar!/suite.dtd")) {
      String suite =
          "<!DOCTYPE suite SYSTEM \""
              + systemId
              + "\"><suite name=\"s\"><test name=\"t\"/></suite>";

      assertThatThrownBy(() -> parse(suite))
          .as(systemId)
          .hasStackTraceContaining(RuntimeBehavior.TESTNG_USE_UNSECURED_URL);
    }
  }

  @Test
  public void aDtdInALocalJarNeedsNoOption() throws Exception {
    Path jar = Files.createTempFile("testng-dtd", ".jar");
    try {
      try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(jar))) {
        // No system accepts this name for a file, but it is correct for an entry.
        zip.putNextEntry(new ZipEntry("local\0.dtd"));
        zip.write(
            ("<!ELEMENT suite (test)>\n"
                    + "<!ATTLIST suite name CDATA \"named by the local DTD\">\n"
                    + "<!ELEMENT test EMPTY>\n"
                    + "<!ATTLIST test name CDATA #REQUIRED>\n")
                .getBytes(StandardCharsets.UTF_8));
      }
      String suite =
          "<!DOCTYPE suite SYSTEM \"jar:"
              + jar.toUri()
              + "!/local%00.dtd\"><suite><test name=\"t\"/></suite>";

      assertThat(parse(suite).getName()).isEqualTo("named by the local DTD");
    } finally {
      Files.delete(jar);
    }
  }

  /**
   * TestNG uses its own DTD. On Windows, the XML parser makes a {@code file:} URL of the paths with
   * a drive, and the file does not exist.
   */
  @Test
  public void aSystemIdThatIsNotAUrlGivesTheDtdOfTestNG() {
    List<String> systemIds =
        new ArrayList<>(List.of("C:\\suites\\suite.dtd", "C:/suites/suite.dtd"));
    if (File.separatorChar != '\\') {
      // On Windows, this is a file on a network share.
      systemIds.add("\\\\server\\share\\suite.dtd");
    }
    for (String systemId : systemIds) {
      String suite =
          "<!DOCTYPE suite SYSTEM \""
              + systemId
              + "\"><suite name=\"s\"><test name=\"t\"/></suite>";

      assertThat(parse(suite).getName()).as(systemId).isEqualTo("s");
    }
  }

  private static XmlSuite parse(String suite) {
    return new SuiteXmlParser()
        .parse(
            "suite.xml", new ByteArrayInputStream(suite.getBytes(StandardCharsets.UTF_8)), false);
  }

  /**
   * Deletes every path, so that one failure does not leave the rest behind. The suite runs in one
   * fork per two cores, so leaking a directory holding a copy of the DTD on every build adds up.
   *
   * <p>Deletion is not assumed to succeed. It used to fail on Windows, where the entity resolver
   * handed the DTD stream to {@code InputSource} without closing it and the lingering handle
   * blocked the delete; #3334 now buffers and closes it, but a cleanup that hides the assertion it
   * was cleaning up after is worth avoiding whatever the cause.
   */
  private static void deleteAll(Path... paths) throws IOException {
    IOException failures = null;
    for (Path path : paths) {
      try {
        Files.deleteIfExists(path);
      } catch (IOException e) {
        if (failures == null) {
          failures = new IOException("Failed to clean up the temporary DTD fixture");
        }
        failures.addSuppressed(e);
      }
    }
    if (failures != null) {
      throw failures;
    }
  }

  /**
   * A doctype with only an internal subset counts as a declared doctype.
   *
   * <p>{@code resolveEntity} never fires for one, so tracking the declaration there treated such a
   * suite as having none: it was advised to add the doctype it had just written, and its violations
   * were dropped even under strict. The internal subset is a grammar that does not declare {@code
   * <suite>}, so a validating parser rightly rejects the document -- and that rejection now reaches
   * the user.
   *
   * <p>Asserted through both parsers, because they fail differently. The one built here registers
   * the lexical handler itself, so it only proves that {@code startDTD} is honoured once delivered.
   * {@link SuiteXmlParser} is the only path that goes through {@link XMLParser#parse}, which is
   * where the handler is registered -- and this is the one case where that registration matters,
   * since {@code resolveEntity} cannot stand in for it. Breaking the registration used to leave
   * every XML test green.
   */
  @Test
  public void strictModeRejectsASuiteWhoseDoctypeHasOnlyAnInternalSubset() throws Exception {
    System.setProperty(RuntimeBehavior.XML_VALIDATION_MODE, "strict");

    assertThatThrownBy(() -> parseValidating(INTERNAL_SUBSET_SUITE))
        .isInstanceOf(SAXParseException.class);

    try (InputStream stream =
        Files.newInputStream(Paths.get(getPathToResource(INTERNAL_SUBSET_SUITE)))) {
      assertThatThrownBy(() -> new SuiteXmlParser().parse(INTERNAL_SUBSET_SUITE, stream, false))
          .isInstanceOf(TestNGException.class)
          .hasRootCauseInstanceOf(SAXParseException.class);
    }
  }

  /**
   * A suite with no doctype at all must keep parsing, even under strict.
   *
   * <p>Such a document used to be validated by nothing: a validating parser only reported "no
   * grammar found", and those errors were suppressed because neither {@code startDTD} nor {@code
   * resolveEntity} fires. It is now validated against the bundled schema instead, so what keeps
   * strict mode usable for the many suites that never declared a doctype is that they satisfy the
   * schema -- not that their violations are discarded. A schema that rejected them, or a gate that
   * let "no grammar found" through, would break all of them at once; this pins both.
   *
   * <p>Written inline because the fixtures named {@code xml/*WithoutDoctype.xml} all declare one:
   * they are byte-identical to their {@code WithDoctype} counterparts apart from the root element's
   * case.
   *
   * <p>The hint asking for a doctype is not asserted. It goes through {@code Logger}, and the test
   * runtime classpath carries slf4j-api with no provider, so the NOP logger swallows it.
   */
  @Test
  public void strictModeStillAcceptsASuiteWithNoDoctype() {
    System.setProperty(RuntimeBehavior.XML_VALIDATION_MODE, "strict");
    String xml =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<suite name=\"NoDoctype\">\n"
            + "  <test name=\"t\"><classes><class name=\"test.sample.C\"/></classes></test>\n"
            + "</suite>\n";

    assertThatCode(
            () -> {
              InputStream stream = new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8));
              assertThat(new SuiteXmlParser().parse("no-doctype.xml", stream, false).getName())
                  .isEqualTo("NoDoctype");
            })
        .doesNotThrowAnyException();
  }

  /**
   * The lexical handler property is optional in SAX, so a parser may reject it and {@code
   * XMLParser.registerLexicalHandler} carries on without it. What the two tests below pin is what
   * that costs and what it does not.
   *
   * <p>An external doctype is still detected, because {@code resolveEntity} sets the flag too. That
   * redundancy is the whole point of the fallback, and until now nothing held it in place: removing
   * it left all 3456 XML tests green.
   */
  @Test
  public void anExternalDoctypeIsStillDetectedWithoutLexicalEvents() {
    System.setProperty(RuntimeBehavior.XML_VALIDATION_MODE, "strict");

    assertThatThrownBy(() -> parseValidating(pathOf(INVALID_SUITE), false))
        .isInstanceOf(SAXParseException.class);
  }

  /**
   * The cost of the same situation, for a parser built by hand: a doctype with only an internal
   * subset goes unnoticed, since {@code resolveEntity} is never called for one.
   *
   * <p>No longer the cost on the path users take. {@link XMLParser#parse} reads the prologue before
   * building a parser, and tells the handler what it found, so a suite is judged the same way
   * whether or not the parser accepted the lexical handler -- see {@link
   * #aDoctypeFoundBeforeTheParseIsEnoughToReportViolations()}. This stays to pin what SAX alone
   * reports, so that the two sources cannot be confused for one.
   */
  @Test
  public void anInternalSubsetIsMissedWithoutLexicalEvents() {
    System.setProperty(RuntimeBehavior.XML_VALIDATION_MODE, "strict");

    assertThatCode(
            () ->
                assertThat(parseValidating(pathOf(INTERNAL_SUBSET_SUITE), false).getName())
                    .isEqualTo("InternalSubsetOnly"))
        .doesNotThrowAnyException();
  }

  /**
   * What the prologue scan found is enough on its own to have violations reported.
   *
   * <p>The lexical handler is optional in SAX, and without it a doctype carrying only an internal
   * subset reaches neither {@code startDTD} nor {@code resolveEntity}. Reporting used to be gated
   * on those two alone, so such a suite had its violations discarded even under strict. Asserted
   * without either event, which is the only way to tell the prologue apart from the SAX events that
   * normally arrive alongside it.
   */
  @Test
  public void aDoctypeFoundBeforeTheParseIsEnoughToReportViolations() throws Exception {
    System.setProperty(RuntimeBehavior.XML_VALIDATION_MODE, "strict");
    SAXParseException violation = new SAXParseException("not conforming", null);

    TestNGContentHandler unaware = new TestNGContentHandler("no-events.xml", false);
    assertThatCode(() -> unaware.error(violation))
        .as("with no grammar known, a violation is still discarded")
        .doesNotThrowAnyException();

    TestNGContentHandler told = new TestNGContentHandler("no-events.xml", false);
    told.doctypeDeclared();
    assertThatThrownBy(() -> told.error(violation))
        .as("the doctype seen in the prologue is enough, with no lexical or entity event")
        .isSameAs(violation);
  }

  private static Path pathOf(String suiteFile) {
    return Paths.get(getPathToResource(suiteFile));
  }

  @Test
  public void anUnknownModeFallsBackToWarn() {
    System.setProperty(RuntimeBehavior.XML_VALIDATION_MODE, "not-a-mode");

    assertThat(XmlValidationMode.current()).isEqualTo(XmlValidationMode.WARN);
  }

  @Test
  public void theDefaultModeIsWarn() {
    System.clearProperty(RuntimeBehavior.XML_VALIDATION_MODE);

    assertThat(XmlValidationMode.current()).isEqualTo(XmlValidationMode.WARN);
    assertThat(XmlValidationMode.WARN.isValidating()).isTrue();
    assertThat(XmlValidationMode.OFF.isValidating()).isFalse();
  }

  /**
   * {@code toUpperCase()} without a locale maps 'i' to 'İ' in Turkish, which turned {@code strict}
   * into an unknown value and silently degraded it to the default. The CI matrix has a {@code
   * tr_TR} axis, so this was a live failure rather than a theoretical one.
   *
   * <p>Mutating the default locale is process wide; it is restored in a {@code finally} and the
   * enclosing {@code <test>} of testng.xml runs single threaded.
   */
  @Test
  public void theModeIsParsedIndependentlyOfTheDefaultLocale() {
    Locale previousLocale = Locale.getDefault();
    Locale.setDefault(new Locale("tr", "TR"));
    try {
      assertThat(modeOf("strict")).isEqualTo(XmlValidationMode.STRICT);
      assertThat(modeOf("STRICT")).isEqualTo(XmlValidationMode.STRICT);
      assertThat(modeOf("  Strict  ")).isEqualTo(XmlValidationMode.STRICT);
      assertThat(modeOf("off")).isEqualTo(XmlValidationMode.OFF);
      assertThat(modeOf("warn")).isEqualTo(XmlValidationMode.WARN);
    } finally {
      Locale.setDefault(previousLocale);
    }
  }

  private static XmlValidationMode modeOf(String spelling) {
    System.setProperty(RuntimeBehavior.XML_VALIDATION_MODE, spelling);
    return XmlValidationMode.current();
  }

  /**
   * Parses with a validating parser created here rather than with {@link SuiteXmlParser}, so that
   * only the reporting path is under test. It must mirror how {@code XMLParser} configures its own
   * parser, or the two would drift apart and these tests would stop describing production.
   */
  private static XmlSuite parseValidating(String suiteFile) throws Exception {
    return parseValidating(Paths.get(getPathToResource(suiteFile)));
  }

  private static XmlSuite parseValidating(Path path) throws Exception {
    return parseValidating(path, true);
  }

  /**
   * @param withLexicalHandler whether to register the lexical handler, as {@code XMLParser.parse}
   *     does. Passing {@code false} reproduces a parser that rejects the property: the handler then
   *     never receives {@code startDTD}, which is the situation the {@code resolveEntity} fallback
   *     exists for.
   */
  private static XmlSuite parseValidating(Path path, boolean withLexicalHandler) throws Exception {
    SAXParserFactory factory = SAXParserFactory.newInstance();
    factory.setValidating(true);
    TestNGContentHandler handler = new TestNGContentHandler(path.toString(), false);
    SAXParser parser = factory.newSAXParser();
    if (withLexicalHandler) {
      // Same wiring as XMLParser.parse. Without it startDTD is never delivered, the handler
      // believes no doctype was declared, and every violation is discarded -- so the parser built
      // here has to be configured like the real one or these tests would prove nothing.
      parser.setProperty("http://xml.org/sax/properties/lexical-handler", handler);
    }
    try (InputStream stream = Files.newInputStream(path)) {
      InputSource source = new InputSource(stream);
      // The system id matters: without it a relative doctype cannot be resolved, so TestNG falls
      // back to substituting its own DTD and the "suite points at its own DTD" case would silently
      // exercise the substituted path instead.
      source.setSystemId(path.toUri().toString());
      parser.parse(source, handler);
    }
    return Objects.requireNonNull(handler.getSuite(), "a successful parse produces a suite");
  }
}
