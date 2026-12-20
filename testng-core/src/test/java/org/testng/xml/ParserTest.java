package org.testng.xml;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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

  @Test
  public void childSuitesAreOpenedFromTheirPathWhenRootComesFromAStream() throws Exception {
    Path child = Files.createTempFile("child-suite", ".xml");
    try {
      Files.writeString(
          child,
          "<!DOCTYPE suite SYSTEM \"https://testng.org/testng-1.1.dtd\">\n"
              + "<suite name=\"Child\"><test name=\"T\"><classes>"
              + "<class name=\"java.lang.Object\"/></classes></test></suite>");
      String childPath =
          child
              .toAbsolutePath()
              .toString()
              .replace("&", "&amp;")
              .replace("<", "&lt;")
              .replace(">", "&gt;")
              .replace("\"", "&quot;");
      String root =
          "<!DOCTYPE suite SYSTEM \"https://testng.org/testng-1.1.dtd\">\n"
              + "<suite name=\"Root\"><suite-files><suite-file path=\""
              + childPath
              + "\"/></suite-files></suite>";
      Parser parser = new Parser(new ByteArrayInputStream(root.getBytes(StandardCharsets.UTF_8)));
      List<XmlSuite> suites = parser.parseToList();
      assertThat(suites).hasSize(1);
      assertThat(suites.get(0).getName()).isEqualTo("Root");
      assertThat(suites.get(0).getChildSuites()).hasSize(1);
      assertThat(suites.get(0).getChildSuites().get(0).getName()).isEqualTo("Child");
    } finally {
      Files.deleteIfExists(child);
    }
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
}
