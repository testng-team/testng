package org.testng.xml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static test.TestHelper.createRandomDirectory;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.testng.TestNGException;
import org.testng.annotations.DataProvider;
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

  @Test(description = "GITHUB-4049")
  public void anXmlFileThatIsNotASuiteIsAnError() throws Exception {
    Path file = Files.writeString(createRandomDirectory().resolve("pom.xml"), "<project/>");

    assertThatThrownBy(() -> SuiteFileReader.read(file.toString(), false))
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining(file.toRealPath().toString())
        .hasMessageContaining("<suite>");
  }

  @DataProvider
  public Object[][] tagsOfASuite() {
    return new Object[][] {
      {"<test name=\"test\"/>"},
      {"<suite-files/>"},
      {"<suite-file path=\"other.xml\"/>"},
      {"<parameter name=\"name\" value=\"value\"/>"},
      {"<method-selectors/>"},
      {"<method-selector/>"},
      {"<selector-class name=\"Selector\"/>"},
      {"<script language=\"groovy\"/>"},
      {"<packages/>"},
      {"<package name=\"some\"/>"},
      {"<classes/>"},
      {"<class name=\"Some\"/>"},
      {"<methods/>"},
      {"<include name=\"some\"/>"},
      {"<exclude name=\"some\"/>"},
      {"<listeners/>"},
      {"<listener class-name=\"Some\"/>"},
      {"<groups/>"},
      {"<run/>"},
      {"<define name=\"some\"/>"},
      {"<dependencies/>"},
      {"<group name=\"some\"/>"},
    };
  }

  @Test(description = "GITHUB-4049", dataProvider = "tagsOfASuite")
  public void anXmlFileWithATagOutsideASuiteIsAnError(String content) throws Exception {
    Path file = Files.writeString(createRandomDirectory().resolve("suite.xml"), content);

    assertThatThrownBy(() -> SuiteFileReader.read(file.toString(), false))
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining(file.toRealPath().toString())
        .hasMessageContaining("<suite>");
  }

  /** An IDE reads the suites of a project whose classes it must not run. */
  @Test(description = "GITHUB-4049")
  public void theReaderDoesNotInitializeTheClasses() throws Exception {
    String name = InitializedSample.class.getName();
    Path file =
        Files.writeString(
            createRandomDirectory().resolve("suite.xml"),
            ("<suite name=\"suite\" object-factory=\"%1$s\">"
                    + "<listeners><listener class-name=\"%1$s\"/></listeners>"
                    + "<test name=\"test\"><classes><class name=\"%1$s\"/></classes></test>"
                    + "</suite>")
                .formatted(name));

    assertThat(initializesTheSample(file, false)).isFalse();
    assertThat(initializesTheSample(file, true)).as("the classes are loaded").isTrue();
  }

  /**
   * Reads the file with TestNG and the sample in a class loader of their own, so the result does
   * not depend on what this JVM initialized before.
   */
  private static boolean initializesTheSample(Path file, boolean loadClasses) throws Exception {
    List<URL> classPath = new ArrayList<>();
    for (String entry : System.getProperty("java.class.path").split(File.pathSeparator, -1)) {
      classPath.add(Path.of(entry).toUri().toURL());
    }
    Thread thread = Thread.currentThread();
    ClassLoader previous = thread.getContextClassLoader();
    try (URLClassLoader loader =
        new URLClassLoader(classPath.toArray(new URL[0]), ClassLoader.getPlatformClassLoader())) {
      thread.setContextClassLoader(loader);
      loader
          .loadClass(SuiteFileReader.class.getName())
          .getMethod("read", String.class, boolean.class)
          .invoke(null, file.toString(), loadClasses);
      return loader.loadClass(Marker.class.getName()).getField("initialized").getBoolean(null);
    } finally {
      thread.setContextClassLoader(previous);
    }
  }

  /** Each path is relative to the file that names it, not to the first file. */
  @Test(description = "GITHUB-4049")
  public void aSuiteFileIsRelativeToTheFileThatNamesIt() throws Exception {
    Path folder = createRandomDirectory();
    Path nested = Files.createDirectories(folder.resolve("nested/deep"));
    Files.writeString(nested.resolve("leaf.xml"), "<suite name=\"leaf\"/>");
    Files.writeString(folder.resolve("nested/middle.xml"), parentOf("middle", "deep/leaf.xml"));
    Path root =
        Files.writeString(folder.resolve("root.xml"), parentOf("root", "nested/middle.xml"));

    XmlSuite middle = SuiteFileReader.read(root.toString(), false).getChildSuites().get(0);

    assertThat(middle.getName()).isEqualTo("middle");
    assertThat(middle.getChildSuites())
        .singleElement()
        .extracting(XmlSuite::getName)
        .isEqualTo("leaf");
  }

  /** The rule of a run also holds here: no access to a plain HTTP URL. */
  @Test(description = "GITHUB-4049", dataProvider = "unsafeDoctypes")
  public void theReaderRefusesAnHttpUrl(String doctype) throws Exception {
    Path file =
        Files.writeString(
            createRandomDirectory().resolve("suite.xml"),
            "<!DOCTYPE suite " + doctype + "><suite name=\"suite\">&entity;</suite>");

    assertThatThrownBy(() -> SuiteFileReader.read(file.toString(), false))
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining("disables loading DTD from unsecured Urls");
  }

  @DataProvider
  public Object[][] unsafeDoctypes() {
    return new Object[][] {
      {"SYSTEM \"http://localhost:1/suite.dtd\""},
      {"[<!ENTITY entity SYSTEM \"http://localhost:1/entity\">]"},
    };
  }

  private static String parentOf(String name, String child) {
    return "<suite name=\"%s\"><suite-files><suite-file path=\"%s\"/></suite-files></suite>"
        .formatted(name, child);
  }

  public static class Marker {
    public static boolean initialized;
  }

  /** It says so when the JVM initializes it. */
  public static class InitializedSample {
    static {
      Marker.initialized = true;
    }
  }
}
