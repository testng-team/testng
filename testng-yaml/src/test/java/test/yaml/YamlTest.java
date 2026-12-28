package test.yaml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static test.TestHelper.createRandomDirectory;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.testng.TestNGException;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.xml.SuiteXmlParser;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;
import org.testng.xml.internal.Parser;
import org.testng.xml.internal.XmlSuiteUtils;
import org.testng.yaml.Yaml;
import org.testng.yaml.YamlParser;
import test.SimpleBaseTest;

public class YamlTest extends SimpleBaseTest {
  public static final String CLASS_NOT_FOUND_MESSAGE = "Cannot find class in classpath";

  @DataProvider
  public Object[][] dp() {
    return new Object[][] {
      new Object[] {"a1"}, new Object[] {"a2"}, new Object[] {"a3"}, new Object[] {"a4"},
    };
  }

  @Test(
      description =
          "Validate that the YamlParser accepts yaml files with a .yaml or a .yml file extension, but not other file types.")
  public void accept() {
    YamlParser yamlParser = new YamlParser();
    assertThat(yamlParser.accept("TestSuite.yml")).isTrue();
    assertThat(yamlParser.accept("TestSuite.yaml")).isTrue();
    assertThat(yamlParser.accept("TestSuite.xml")).isFalse();
  }

  @Test(description = "GITHUB-4069: a drive letter is not the scheme of a URI")
  public void acceptAWindowsPathWithForwardSlashes() {
    YamlParser yamlParser = new YamlParser();
    assertThat(yamlParser.accept("C:/suites/testng.yaml")).isTrue();
    assertThat(yamlParser.accept("C:\\suites\\testng.yml")).isTrue();
    assertThat(yamlParser.accept("http://example.com/testng.yaml")).isFalse();
  }

  @Test(description = "GITHUB-4069")
  public void anAbsolutePathCanHaveForwardSlashes() throws IOException {
    Path folder = createRandomDirectory().toRealPath();
    Path child = Files.writeString(folder.resolve("child.yaml"), "name: child\n");
    Path parent =
        Files.writeString(
            folder.resolve("parent.yaml"),
            "name: parent\nsuiteFiles:\n  - " + withForwardSlashes(child) + "\n");

    XmlSuite suite = new Parser(withForwardSlashes(parent)).parseToList().get(0);

    assertThat(suite.getFileName()).isEqualTo(parent.toString());
    assertThat(suite.getChildSuites())
        .singleElement()
        .extracting(XmlSuite::getFileName)
        .isEqualTo(child.toString());
  }

  private static String withForwardSlashes(Path path) {
    return path.toString().replace('\\', '/');
  }

  @Test(dataProvider = "dp")
  public void compareFiles(String name) throws IOException {
    Collection<XmlSuite> s1 = parseSuiteFile(name + ".yaml");
    Collection<XmlSuite> s2 = parseSuiteFile(name + ".xml");

    assertThat(s1).isEqualTo(s2);
  }

  /**
   * Classes are not resolved, because the fixtures name classes of TestNG's own test suite and this
   * module does not carry them. Nothing is lost: {@code XmlClass.equals} compares the name, never
   * the resolved {@link Class}, so what {@code compareFiles} asserts is unchanged.
   */
  private static Collection<XmlSuite> parseSuiteFile(String fileName) throws IOException {
    Parser parser = new Parser(getPathToResource("yaml" + File.separator + fileName));
    parser.setLoadClasses(false);
    return parser.parse();
  }

  @Test(description = "GITHUB-1787")
  public void testParameterInclusion() throws IOException {
    String file = getPathToResource("yaml/1787.xml");
    XmlSuite xmlSuite = new SuiteXmlParser().parse(file, new FileInputStream(file), false);

    XmlSuite reparsed = parseYaml(file, Yaml.toYaml(xmlSuite).toString());

    assertThat(reparsed.getParameters()).containsEntry("suiteLevel", "suiteValue");
    XmlTest test = reparsed.getTests().get(0);
    assertThat(test.getLocalParameters()).containsEntry("testLevel", "testValue");
    assertThat(test.getClasses().get(0).getIncludedMethods())
        .extracting(include -> include.getLocalParameters().get("teqUid"))
        .containsExactly("Teq1", "Teq2", "Teq3");
  }

  @Test(description = "GITHUB-2078")
  public void testXmlDependencyGroups() throws IOException {
    String actualXmlFile = getPathToResource("yaml/2078.xml");
    XmlSuite actualXmlSuite =
        new SuiteXmlParser().parse(actualXmlFile, new FileInputStream(actualXmlFile), false);
    String expectedYamlFile = getPathToResource("yaml/2078.yaml");
    String expectedYaml =
        new String(Files.readAllBytes(Paths.get(expectedYamlFile)), StandardCharsets.UTF_8);

    String actualYaml = Yaml.toYaml(actualXmlSuite).toString();

    assertThat(actualYaml).isEqualToNormalizingNewlines(expectedYaml);
    // The golden file cannot make this distinction on its own: folding the line at the first of
    // the two spaces would collapse them, and the result would still read as a plausible list of
    // dependencies.
    assertThat(parseYaml(actualXmlFile, actualYaml).getTests().get(0).getXmlDependencyGroups())
        .containsEntry("c", "a  b");
  }

  /**
   * A suite level {@code <define>} has no YAML key: {@code XmlSuite} exposes no {@code metaGroups}
   * property, unlike {@code XmlTest}. Writing one anyway produced a file the reader rejects
   * outright, and no YAML fixture can cover it because no YAML fixture can declare one.
   */
  @Test
  public void suiteLevelMetaGroupsAreNotWritten() throws IOException {
    String file = getPathToResource("xml/suite-level-groups.xml");
    XmlSuite xmlSuite = new SuiteXmlParser().parse(file, new FileInputStream(file), false);

    XmlSuite reparsed = parseYaml(file, Yaml.toYaml(xmlSuite).toString());

    assertThat(reparsed.getIncludedGroups()).containsExactly("PlatformTests");
  }

  @Test(description = "GITHUB-2689")
  public void testLoadClassesFlag() throws IOException {
    YamlParser yamlParser = new YamlParser();
    String yamlSuiteFile = getPathToResource("yaml/suiteWithNonExistentTest.yaml");

    try {
      yamlParser.parse(yamlSuiteFile, new FileInputStream(yamlSuiteFile), false);
    } catch (Throwable throwable) {
      Throwable rootCause = getRootCause(throwable);
      String rootCauseMessage = rootCause.getMessage();
      if (rootCauseMessage.contains(CLASS_NOT_FOUND_MESSAGE)) {
        throw new AssertionError("TestNG shouldn't attempt to load test class", throwable);
      }

      throw new AssertionError("Yaml parser failed to parse suite", throwable);
    }
  }

  /**
   * A YAML suite must fail the way an XML one does. {@code ISuiteParser} declares {@code
   * TestNGException} and {@code SuiteXmlParser} wraps its SAX failures, so a snakeyaml error
   * escaping raw would leave callers with two contracts to handle.
   */
  @Test
  public void aSuiteOutsideTheSchemaIsReportedAsATestNGException() {
    String document = "name: S\nfileName: elsewhere.yaml\n";

    assertThatThrownBy(
            () ->
                new YamlParser()
                    .parse(
                        "schema.yaml",
                        new ByteArrayInputStream(document.getBytes(StandardCharsets.UTF_8)),
                        false))
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining("Unknown key \"fileName\" in a <suite>");
  }

  @Test(description = "GITHUB-2857")
  public void testXmlTestIndex() throws IOException {
    YamlParser yamlParser = new YamlParser();
    String yamlSuiteFile = getPathToResource("yaml/testXmlTestIndex.yaml");
    XmlSuite suite = yamlParser.parse(yamlSuiteFile, new FileInputStream(yamlSuiteFile), false);
    List<XmlTest> tests = suite.getTests();
    assertThat(tests.size()).isEqualTo(3);
    for (int i = 0; i < tests.size(); i++) {
      assertThat(tests.get(i).getIndex()).isEqualTo(i);
    }
  }

  /**
   * The YAML parser builds an {@link XmlTest} through the no-argument constructor, which is the one
   * path that used to skip the default name, so a {@code tests:} entry declaring no {@code name:}
   * produced a test whose name was null. No other parser can: the XML reader rejects a &lt;test&gt;
   * with no name attribute outright.
   */
  @Test
  public void aTestDeclaringNoNameCarriesTheDefaultName() throws IOException {
    XmlSuite suite = parseSuiteFile("twoUnnamedTests.yaml").iterator().next();

    assertThat(suite.getTests().get(0).getName()).startsWith("Default XmlTest name ");
  }

  /**
   * Two nameless tests used to collide on the null name and be rejected as duplicates called
   * "null"; they now carry different defaults, which is what two nameless &lt;test&gt; tags built
   * any other way have always carried.
   */
  @Test
  public void twoTestsDeclaringNoNameAreNotDuplicates() throws IOException {
    List<XmlSuite> suites = new ArrayList<>(parseSuiteFile("twoUnnamedTests.yaml"));

    // Used to raise "Two tests in the same suite [TwoUnnamedTestsSuite] cannot have the same
    // name: null".
    assertThatCode(() -> XmlSuiteUtils.validateIfSuitesContainDuplicateTests(suites))
        .doesNotThrowAnyException();
  }

  /**
   * A {@code name:} key that is present but empty, or blank, is a malformed document rather than an
   * unnamed test -- which is what the XML reader has always answered for the same input. The {@code
   * requireNonNull} inside {@link XmlTest#setName} stays the last resort for a programmatic caller;
   * the reader names the error in the reader's own terms.
   */
  @Test(dataProvider = "namelessTests")
  public void aTestDeclaringNoUsableNameIsRejected(String document) {
    assertThatThrownBy(() -> parseYaml("nameless.yaml", document))
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining("A <test> of a YAML suite must carry a name");
  }

  @DataProvider
  public Object[][] namelessTests() {
    return new Object[][] {
      {"name: S\ntests:\n  - name:\n"},
      {"name: S\ntests:\n  - name: ''\n"},
      {"name: S\ntests:\n  - name: '   '\n"},
    };
  }

  @Test
  public void withoutAStreamTheFileIsRead() throws IOException {
    assertThat(Yaml.parse(getPathToResource("yaml/a1.yaml"), null, false).getName())
        .isEqualTo("SingleSuite");
    assertThatThrownBy(() -> Yaml.parse("missing.yaml", null, false))
        .isInstanceOf(NoSuchFileException.class);
  }

  private static XmlSuite parseYaml(String fileName, String yaml) throws IOException {
    byte[] bytes = yaml.getBytes(StandardCharsets.UTF_8);
    return Yaml.parse(fileName, new ByteArrayInputStream(bytes), false);
  }

  private Throwable getRootCause(Throwable throwable) {
    return throwable.getCause() != null ? getRootCause(throwable.getCause()) : throwable;
  }
}
