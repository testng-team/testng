package org.testng.xml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static test.TestHelper.createRandomDirectory;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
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

  @Test(description = "The parent and the current folder, and a path and a file: URI")
  public void aChildSuiteIsFoundByItsPathOrItsUri() throws Exception {
    Path folder = Files.createDirectory(createRandomDirectory().resolve("a+b 100% #1"));
    Path child = Files.writeString(folder.resolve("child.xml"), "<suite name=\"child\"/>");

    for (String file :
        List.of(
            "child.xml",
            "file:child.xml",
            child.toString(),
            child.toUri().toString(),
            XML_FILE_NAME,
            Path.of(XML_FILE_NAME).toUri().toString())) {
      Path parent = Files.writeString(folder.resolve("parent.xml"), parentOf(file));

      for (String root : List.of(parent.toString(), parent.toUri().toString())) {
        XmlSuite suite = new Parser(root).parseToList().get(0);

        assertThat(suite.getFileName()).isEqualTo(parent.toRealPath().toString());
        assertThat(suite.getChildSuites())
            .as(file)
            .singleElement()
            .extracting(XmlSuite::getFileName)
            .isEqualTo(
                (file.endsWith("a.xml") ? Path.of(XML_FILE_NAME) : child).toRealPath().toString());
      }
    }
  }

  @Test(description = "The exception names the file")
  public void aSuiteThatDoesNotExistIsAnError() throws Exception {
    Path folder = createRandomDirectory();
    Path missing = folder.resolve("missing.xml");
    Path parent = Files.writeString(folder.resolve("parent.xml"), parentOf("missing.xml"));
    Parser root = new Parser(missing.toString());
    Parser child = new Parser(parent.toString());

    assertThatThrownBy(root::parse)
        .isInstanceOf(NoSuchFileException.class)
        .hasMessageContaining("missing.xml");
    assertThat(root.lastParseFailedInChildSuite()).isFalse();
    assertThatThrownBy(child::parse)
        .isInstanceOf(NoSuchFileException.class)
        .hasMessageContaining("missing.xml");
    assertThat(child.lastParseFailedInChildSuite()).isTrue();
  }

  @Test(description = "GITHUB-4069")
  public void anAbsolutePathCanHaveForwardSlashes() throws Exception {
    Path folder = createRandomDirectory();
    Path child = Files.writeString(folder.resolve("child.xml"), "<suite name=\"child\"/>");
    Path parent =
        Files.writeString(folder.resolve("parent.xml"), parentOf(withForwardSlashes(child)));

    XmlSuite suite = new Parser(withForwardSlashes(parent)).parseToList().get(0);

    assertThat(suite.getFileName()).isEqualTo(parent.toRealPath().toString());
    assertThat(suite.getChildSuites())
        .singleElement()
        .extracting(XmlSuite::getFileName)
        .isEqualTo(child.toRealPath().toString());
  }

  @Test(
      description = "GITHUB-4069: a file that does not exist, and not a URI that no parser accepts",
      dataProvider = "windowsPaths")
  public void aDriveLetterIsNotAUriScheme(String path) throws Exception {
    Path parent = Files.writeString(createRandomDirectory().resolve("p.xml"), parentOf(path));

    assertThat(Parser.canParse(path)).isTrue();
    for (String root : List.of(path, parent.toString())) {
      assertThatThrownBy(new Parser(root)::parse)
          .isInstanceOf(NoSuchFileException.class)
          .hasMessageContaining("missing.xml");
    }
  }

  @DataProvider
  public Object[][] windowsPaths() {
    return new Object[][] {
      {"C:/not/there/missing.xml"}, {"c:/missing.xml"}, {"C:\\not\\there\\missing.xml"}
    };
  }

  @Test(description = "GITHUB-4069: a drive letter with a slash is a path on every system")
  public void aParserCannotTakeAWindowsPathForItsScheme() throws Exception {
    // FakeHttpXmlParser accepts these texts.
    for (String uri : List.of("db:/suite.xml", "x:suite.xml")) {
      assertThat(new Parser(uri).parseToList())
          .as(uri)
          .extracting(XmlSuite::getName)
          .containsExactly("fake_suite");
    }
    for (String path : List.of("x:/suite.xml", "x:\\suite.xml")) {
      assertThatThrownBy(new Parser(path)::parse).as(path).isInstanceOf(NoSuchFileException.class);
    }
  }

  @Test(description = "GITHUB-4069", dataProvider = "otherUris")
  public void aUriWithAnotherSchemeIsNotAFile(String uri) {
    assertThat(Parser.hasFileScheme(uri)).isFalse();
  }

  @DataProvider
  public Object[][] otherUris() {
    return new Object[][] {
      {"http://example.com/testng.xml"}, {"db:/testng.xml"}, {"x:testng.xml"},
    };
  }

  @Test(description = "The current folder has no testng.xml")
  public void aSuiteCanComeFromAStream() throws Exception {
    InputStream stream =
        new ByteArrayInputStream("<suite name=\"stream\"/>".getBytes(StandardCharsets.UTF_8));

    assertThat(new Parser(stream).parseToList())
        .extracting(XmlSuite::getName)
        .containsExactly("stream");
  }

  private static String withForwardSlashes(Path path) throws IOException {
    return path.toRealPath().toString().replace('\\', '/');
  }

  private static String parentOf(String childSuite) {
    return "<suite name=\"parent\"><suite-files><suite-file path=\""
        + childSuite
        + "\"/></suite-files></suite>";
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
