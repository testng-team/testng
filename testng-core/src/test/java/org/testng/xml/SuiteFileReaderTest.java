package org.testng.xml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static test.TestHelper.createRandomDirectory;

import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import org.testng.TestNGException;
import org.testng.annotations.Test;

public class SuiteFileReaderTest {

  private static final String UNKNOWN_CLASS =
      "<test name=\"test\"><classes><class name=\"not.Found\"/></classes></test>";

  @Test(description = "GITHUB-4066")
  public void theSuiteHasItsChildSuites() throws Exception {
    Path folder = createRandomDirectory();
    Files.writeString(folder.resolve("child.xml"), "<suite name=\"child\"/>");
    Path parent =
        Files.writeString(
            folder.resolve("parent.xml"),
            "<suite name=\"parent\"><suite-files><suite-file path=\"child.xml\"/></suite-files>"
                + "</suite>");

    XmlSuite suite = SuiteFileReader.read(parent.toString(), true);

    assertThat(suite.getName()).isEqualTo("parent");
    assertThat(suite.getFileName()).isEqualTo(parent.toRealPath().toString());
    assertThat(suite.getChildSuites())
        .singleElement()
        .extracting(XmlSuite::getName)
        .isEqualTo("child");
  }

  @Test(description = "GITHUB-4066")
  public void theClassesAreNeededOnlyToLoadThem() throws Exception {
    Path file =
        Files.writeString(
            createRandomDirectory().resolve("suite.xml"),
            "<suite name=\"suite\">" + UNKNOWN_CLASS + "</suite>");

    XmlSuite suite = SuiteFileReader.read(file.toString(), false);

    assertThat(suite.getTests().get(0).getXmlClasses())
        .singleElement()
        .extracting(XmlClass::getName)
        .isEqualTo("not.Found");
    assertThatThrownBy(() -> SuiteFileReader.read(file.toString(), true))
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining("not.Found");
  }

  @Test(description = "GITHUB-4066")
  public void aMissingFileIsAnError() throws Exception {
    Path missing = createRandomDirectory().resolve("missing.xml");

    assertThatThrownBy(() -> SuiteFileReader.read(missing.toString(), false))
        .isInstanceOf(NoSuchFileException.class)
        .hasMessageContaining("missing.xml");
  }

  @Test(description = "GITHUB-4066")
  public void aValueThatIsNotANumberIsAnErrorInTheSuiteFile() throws Exception {
    Path file =
        Files.writeString(
            createRandomDirectory().resolve("suite.xml"),
            "<suite name=\"suite\" verbose=\"many\"/>");

    assertThatThrownBy(() -> SuiteFileReader.read(file.toString(), false))
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining(file.toString())
        .hasMessageContaining("many");
  }

  @Test(description = "GITHUB-4066")
  public void aUriThatNoParserReadsIsAnError() {
    assertThatThrownBy(() -> SuiteFileReader.read("unknown:suite", false))
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining("No parser found for the suite unknown:suite");
  }
}
