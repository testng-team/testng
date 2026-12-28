package org.testng.xml;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.fail;
import static test.SimpleBaseTest.getPathToResource;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.testng.TestNGException;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class SuiteXmlParserTest {

  private static final File PARENT = new File(getPathToResource("xml"));

  @DataProvider
  private static Object[][] dp() {
    return new Object[][] {
      {"goodWithDoctype.xml", true},
      {"goodWithoutDoctype.xml", true},
      {"badWithDoctype.xml", false}, // TestNGException -> SAXParseException
      {"badWithoutDoctype.xml", false}, // TestNGException, its root is <Suite>
      {"issue174.xml", true}
    };
  }

  @Test(dataProvider = "dp")
  public void testParse(String fileName, boolean shouldWork) {
    SuiteXmlParser parser = new SuiteXmlParser();

    try (FileInputStream stream = new FileInputStream(new File(PARENT, fileName))) {
      parser.parse(fileName, stream, false);
      if (!shouldWork) {
        fail("Parsing of " + fileName + " is supposed to fail");
      }
    } catch (Exception e) {
      if (shouldWork) {
        fail("Parsing of " + fileName + " is supposed to work");
      }
    }
  }

  @DataProvider
  public Object[][] documentsWithoutASuite() {
    return new Object[][] {{"<project/>"}, {"<classes/>"}, {"<project><classes/></project>"}};
  }

  @Test(description = "GITHUB-4049", dataProvider = "documentsWithoutASuite")
  public void aDocumentWithoutASuiteIsAnError(String content) {
    InputStream stream = new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));

    assertThatThrownBy(() -> new SuiteXmlParser().parse("not-a-suite.xml", stream, false))
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining("not-a-suite.xml")
        .hasMessageContaining("<suite>");
  }
}
