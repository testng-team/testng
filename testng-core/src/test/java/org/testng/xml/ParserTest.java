package org.testng.xml;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.xml.internal.Parser;

public class ParserTest {

  private static final String XML_FILE_NAME = "src/test/resources/a.xml";

  @Test(dataProvider = "dp")
  public void testParsing(String file) throws Exception {
    Parser parser = new Parser(file);
    List<XmlSuite> suites = parser.parseToList();
    assertThat(suites.size()).isEqualTo(1);
  }

  @DataProvider(name = "dp")
  public Object[][] getData() {
    return new Object[][] {
      {XML_FILE_NAME},
      {new File(XML_FILE_NAME).toURI().toString()},
      {"https://localhost:4444/testng.xml"},
      {"https://localhost:4444/testng.xml"}
    };
  }

  @Test(description = "GITHUB-3883")
  public void suiteFileNamedByTwoSuitesIsParsedForEachTagInEitherOrder() throws IOException {
    Path directory = Files.createTempDirectory("testng-duplicate-suite-file-");
    writeSuite(directory.resolve("x.xml"), "X");
    writeSuite(directory.resolve("b.xml"), "B", "x.xml");
    Path bFirst = directory.resolve("b-first.xml");
    Path xFirst = directory.resolve("x-first.xml");
    writeSuite(bFirst, "Root", "b.xml", "x.xml");
    writeSuite(xFirst, "Root", "x.xml", "b.xml");

    for (Path root : List.of(bFirst, xFirst)) {
      XmlSuite suite = new Parser(root.toString()).parseToList().get(0);
      assertThat(childNames(suite)).containsExactlyInAnyOrder("B", "X");
      XmlSuite b =
          suite.getChildSuites().stream()
              .filter(child -> "B".equals(child.getName()))
              .findFirst()
              .orElseThrow();
      assertThat(childNames(b)).containsExactly("X");
    }
  }

  @Test(description = "GITHUB-3883")
  public void suiteFileNamedTwiceByOneSuiteIsParsedForEachTag() throws IOException {
    Path directory = Files.createTempDirectory("testng-duplicate-suite-file-");
    writeSuite(directory.resolve("x.xml"), "X");
    Path root = directory.resolve("root.xml");
    writeSuite(root, "Root", "x.xml", "x.xml");

    XmlSuite suite = new Parser(root.toString()).parseToList().get(0);
    assertThat(childNames(suite)).containsExactly("X", "X");
  }

  @Test(description = "GITHUB-3883")
  public void suiteFilesThatNameEachOtherDoNotLoopForEver() throws IOException {
    Path directory = Files.createTempDirectory("testng-duplicate-suite-file-");
    writeSuite(directory.resolve("a.xml"), "A", "b.xml");
    writeSuite(directory.resolve("b.xml"), "B", "a.xml");

    XmlSuite suite = new Parser(directory.resolve("a.xml").toString()).parseToList().get(0);
    assertThat(childNames(suite)).containsExactly("B");
    assertThat(suite.getChildSuites().get(0).getChildSuites()).isEmpty();
  }

  private static void writeSuite(Path file, String name, String... suiteFiles) throws IOException {
    StringBuilder xml = new StringBuilder();
    xml.append("<suite name=\"").append(name).append("\">\n");
    if (suiteFiles.length > 0) {
      xml.append("  <suite-files>\n");
      for (String suiteFile : suiteFiles) {
        xml.append("    <suite-file path=\"").append(suiteFile).append("\"/>\n");
      }
      xml.append("  </suite-files>\n");
    }
    xml.append("</suite>\n");
    Files.writeString(file, xml.toString());
  }

  private static List<String> childNames(XmlSuite suite) {
    List<String> names = new ArrayList<>();
    for (XmlSuite child : suite.getChildSuites()) {
      names.add(child.getName());
    }
    return names;
  }
}
