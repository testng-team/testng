package org.testng.xml;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/**
 * Which grammar validates a suite file is decided from its prologue, before a parser exists, so a
 * misreading here silently sends a document to the wrong schema -- or to none.
 *
 * <p>The case that motivates reading the prologue rather than searching for the text is the
 * commented-out doctype below: a suite carrying one would otherwise be validated against the DTD it
 * deliberately does not declare.
 */
public class XmlPrologueTest {

  @DataProvider
  public static Object[][] prologues() {
    return new Object[][] {
      {
        "an external doctype", "<!DOCTYPE suite SYSTEM \"https://testng.org/testng-1.1.dtd\">", true
      },
      {"an internal subset", "<!DOCTYPE suite [ <!ENTITY name \"value\"> ]>", true},
      {"no doctype at all", "", false},
      {"a comment, then a doctype", "<!-- a note --><!DOCTYPE suite SYSTEM \"x.dtd\">", true},
      {"a commented-out doctype", "<!-- <!DOCTYPE suite SYSTEM \"x.dtd\"> -->", false},
      {"a comment mentioning the word", "<!-- add a DOCTYPE here -->", false},
      {"a processing instruction", "<?xml-stylesheet href=\"s.xsl\"?>", false},
      {"a processing instruction, then a doctype", "<?pi ?><!DOCTYPE suite SYSTEM \"x\">", true},
      {"a comment spanning lines", "<!--\n<!DOCTYPE suite>\n-->", false},
    };
  }

  @Test(dataProvider = "prologues")
  public void theDoctypeIsFoundOnlyWhereItIsDeclared(
      String description, String prologue, boolean expected) {
    String document =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" + prologue + "\n<suite name=\"s\"/>\n";

    assertThat(XmlPrologue.declaresDoctype(document.getBytes(StandardCharsets.UTF_8)))
        .as("a suite file whose prologue holds %s", description)
        .isEqualTo(expected);
  }

  /**
   * A schema declaration lives on the root element, so it is past the prologue and must not be
   * mistaken for a doctype.
   */
  @Test
  public void aSchemaDeclarationIsNotADoctype() {
    String document =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<suite xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"\n"
            + "       xsi:noNamespaceSchemaLocation=\"https://testng.org/testng-1.1.xsd\"\n"
            + "       name=\"s\"/>\n";

    assertThat(XmlPrologue.declaresDoctype(document.getBytes(StandardCharsets.UTF_8))).isFalse();
  }

  /** Truncated input is the parser's problem to report, not this scanner's to throw on. */
  @Test
  public void anUnterminatedPrologueIsNotADoctype() {
    assertThat(XmlPrologue.declaresDoctype("<!-- unterminated".getBytes(StandardCharsets.UTF_8)))
        .isFalse();
    assertThat(XmlPrologue.declaresDoctype(new byte[0])).isFalse();
  }

  /**
   * A suite file is not always UTF-8, and the answer must not depend on the encoding. Both UTF-16
   * byte orders are covered because they differ in exactly the way a byte-level reading of the
   * document would trip over.
   */
  @Test
  public void aDoctypeIsFoundWhateverTheEncoding() {
    String utf16 =
        "<?xml version=\"1.0\" encoding=\"UTF-16\"?><!DOCTYPE suite SYSTEM \"x\">"
            + "<suite name=\"s\"/>";
    // No encoding declared, so the same bytes stay readable with a byte order mark in front.
    String utf8 = "<?xml version=\"1.0\"?><!DOCTYPE suite SYSTEM \"x\"><suite name=\"s\"/>";

    assertThat(XmlPrologue.declaresDoctype(utf16.getBytes(StandardCharsets.UTF_16BE))).isTrue();
    assertThat(XmlPrologue.declaresDoctype(utf16.getBytes(StandardCharsets.UTF_16LE))).isTrue();
    assertThat(XmlPrologue.declaresDoctype(("﻿" + utf8).getBytes(StandardCharsets.UTF_8)))
        .as("a byte order mark must not hide the declaration behind it")
        .isTrue();
  }

  @DataProvider
  public static Object[][] externalReferences() {
    return new Object[][] {
      {"an external subset", "<!DOCTYPE suite SYSTEM \"%s\">"},
      {"an external subset with a public id", "<!DOCTYPE suite PUBLIC \"-//X//Y//EN\" \"%s\">"},
      {
        "a parameter entity of the internal subset",
        "<!DOCTYPE suite [ <!ENTITY %% external SYSTEM \"%s\"> %%external; ]>"
      },
    };
  }

  /**
   * Only the declaration matters here, and the parse that follows has a resolver for the DTD. A
   * fetch at this point has no time-out, so a server that does not answer would block the run.
   *
   * <p>The server counts the requests. An address that nothing serves is not enough, because the
   * reader hides a failed fetch and still reports the doctype.
   */
  @Test(dataProvider = "externalReferences")
  public void nothingThatTheDoctypeNamesIsFetched(String description, String doctype)
      throws IOException {
    AtomicInteger requests = new AtomicInteger();
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/",
        exchange -> {
          requests.incrementAndGet();
          exchange.sendResponseHeaders(200, -1);
          exchange.close();
        });
    server.start();
    try {
      String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/suite.dtd";
      String document =
          "<?xml version=\"1.0\"?>\n" + doctype.formatted(url) + "\n<suite name=\"s\"/>\n";

      assertThat(XmlPrologue.declaresDoctype(document.getBytes(StandardCharsets.UTF_8)))
          .as("a suite file whose doctype has %s", description)
          .isTrue();
      assertThat(requests).as("requests for %s", description).hasValue(0);
    } finally {
      server.stop(0);
    }
  }
}
