package org.testng.reporters;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.xml.XmlSuite;
import org.w3c.dom.Element;
import test.SimpleBaseTest;
import test.TestHelper;

/** GITHUB-3841: each report of one {@link JUnitXMLReporter} instance gets a file of its own. */
public class JUnitXMLReporterFileNameTest extends SimpleBaseTest {

  @Test(description = "GITHUB-3841")
  public void aSharedInstanceGivesEachReportOfTwoRunsAFileOfItsOwn() throws Exception {
    Path output = TestHelper.createRandomDirectory();
    JUnitXMLReporter shared = new JUnitXMLReporter();

    run(output, shared, suite("S", "T"));
    run(output, shared, suite("S", "T", "T0"));

    // Before the fix, the second report of T got the name T0, and the report of T0 replaced it.
    assertThat(reportedTests(output.resolve("S"))).containsExactlyInAnyOrder("T", "T", "T0");
  }

  @Test(description = "GITHUB-3841")
  public void aTestKeepsItsNameWhenTheSuiteAndTestNamesOfAnotherTestJoinTheSame() throws Exception {
    Path output = TestHelper.createRandomDirectory();

    run(output, new JUnitXMLReporter(), suite("ab", "c"), suite("a", "bc"));

    // Before the fix, the suite name joined to the test name was the same for both tests. So the
    // second report got a number after the test name.
    assertThat(output.resolve("ab").resolve("c.xml")).isRegularFile();
    assertThat(output.resolve("a").resolve("bc.xml")).isRegularFile();
  }

  @Test(description = "GITHUB-3841")
  public void twoSpellingsOfOneOutputDirectoryShareTheFileNames() throws Exception {
    Path output = TestHelper.createRandomDirectory();
    JUnitXMLReporter shared = new JUnitXMLReporter();

    run(output, shared, suite("S", "T"));
    run(output.resolve("."), shared, suite("S", "T"));

    assertThat(reportedTests(output.resolve("S"))).containsExactly("T", "T");
  }

  @Test(description = "GITHUB-3859")
  public void testsWhoseNamesDifferOnlyInCaseEachGetAReport() throws Exception {
    Path output = TestHelper.createRandomDirectory();
    TestNG testng = create(output, suite("S", "T", "t"));
    testng.setUseDefaultListeners(true);
    testng.run();

    // Each test gets its own JUnitXMLReporter instance from the default listeners. Before the
    // fix, the reports were T.xml and t.xml, which are one file on a case-insensitive file
    // system, so the report of t replaced the report of T.
    assertThat(reportedTests(output.resolve("S"))).containsExactlyInAnyOrder("T", "t");
    assertThat(output.resolve("S").resolve("T.xml")).isRegularFile();
    assertThat(output.resolve("S").resolve("t0.xml")).isRegularFile();
    assertThat(output.resolve("S").resolve("t.xml")).doesNotExist();
  }

  public static class PassingSample {
    @Test
    public void ok() {}
  }

  private static void run(Path output, JUnitXMLReporter reporter, XmlSuite... suites) {
    TestNG testng = create(output, suites);
    testng.addListener(reporter);
    testng.run();
  }

  private static XmlSuite suite(String name, String... testNames) {
    XmlSuite suite = createXmlSuite(name);
    for (String testName : testNames) {
      createXmlTest(suite, testName, PassingSample.class);
    }
    return suite;
  }

  /** Returns the test name of each JUnit XML report in the directory. */
  private static List<String> reportedTests(Path directory) throws Exception {
    List<Path> files;
    try (Stream<Path> listing = Files.list(directory)) {
      files = listing.filter(file -> file.toString().endsWith(".xml")).collect(Collectors.toList());
    }
    List<String> names = new ArrayList<>();
    for (Path file : files) {
      Element root =
          DocumentBuilderFactory.newInstance()
              .newDocumentBuilder()
              .parse(file.toFile())
              .getDocumentElement();
      if (XMLConstants.TESTSUITE.equals(root.getTagName())) {
        names.add(root.getAttribute(XMLConstants.ATTR_NAME));
      }
    }
    return names;
  }
}
