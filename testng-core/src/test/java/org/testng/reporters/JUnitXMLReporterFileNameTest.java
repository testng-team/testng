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
    // Compare literal directory entry names: on a case-insensitive file system the path
    // S/t.xml resolves to the T.xml file, so a path-existence check would fail there.
    assertThat(entryNames(output.resolve("S"))).contains("T.xml", "t0.xml").doesNotContain("t.xml");
  }

  @Test(description = "GITHUB-3859")
  public void aSuffixedReportIsNotReplacedByALaterTestOfThatName() throws Exception {
    Path output = TestHelper.createRandomDirectory();
    TestNG testng = create(output, suite("S", "T", "t", "t0"));
    testng.setUseDefaultListeners(true);
    testng.run();

    // The report of t is suffixed to t0.xml because T.xml is taken without case. The later
    // test named t0 must not replace it, even though each test has its own reporter instance.
    assertThat(reportedTests(output.resolve("S"))).containsExactlyInAnyOrder("T", "t", "t0");
  }

  @Test(description = "GITHUB-3859")
  public void aRepeatRunReplacesItsOwnReportWhenTheTestNameHasWhitespace() throws Exception {
    Path output = TestHelper.createRandomDirectory();
    String name = "T\tX\nY\rZ";

    for (int run = 0; run < 2; run++) {
      TestNG testng = create(output, suite("S", name));
      testng.setUseDefaultListeners(true);
      testng.run();
    }

    // The writer stores the name with tab, line feed and carriage return as &#9;, &#10; and
    // &#13;. Before the fix the ownership check decoded &#009;, &#010; and &#013; instead, so it
    // read its own earlier report as another test's and the second run added a numbered report
    // instead of replacing the first.
    assertThat(reportedTests(output.resolve("S"))).containsExactly(name);
  }

  @Test(description = "GITHUB-3859")
  public void aRepeatRunReplacesItsOwnReportWhenTheTestNameHasAnUndefinedCharacter()
      throws Exception {
    Path output = TestHelper.createRandomDirectory();
    // U+0378 is unassigned, so Utils.escapeUnicode replaces it with U+FFFD when the report is
    // written. The ownership check must apply the same replacement, or the second run reads its
    // own earlier report as another test's and adds a numbered report instead of replacing it.
    String name = "T\u0378X";

    for (int run = 0; run < 2; run++) {
      TestNG testng = create(output, suite("S", name));
      testng.setUseDefaultListeners(true);
      testng.run();
    }

    assertThat(reportedTests(output.resolve("S"))).containsExactly("T\uFFFDX");
  }

  @Test(description = "GITHUB-3859")
  public void anUnrecognisedFileWithTheReportNameIsNotOverwritten() throws Exception {
    Path output = TestHelper.createRandomDirectory();
    Path existing = output.resolve("S").resolve("T.xml");
    Files.createDirectories(existing.getParent());
    Files.writeString(existing, "not a report");

    TestNG testng = create(output, suite("S", "T"));
    testng.setUseDefaultListeners(true);
    testng.run();

    // A header with no testsuite name does not prove the file is this test's own report, so the
    // report goes to a numbered name and the existing file is left alone.
    assertThat(Files.readString(existing)).isEqualTo("not a report");
    // The default listeners also write an HTML report (T.html) into the same directory on
    // some setups, so compare only the XML report names.
    assertThat(
            entryNames(output.resolve("S")).stream()
                .filter(name -> name.endsWith(".xml"))
                .collect(Collectors.toList()))
        .containsExactlyInAnyOrder("T.xml", "T0.xml");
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

  /** Returns the literal names of the entries in the directory. */
  private static List<String> entryNames(Path directory) throws Exception {
    try (Stream<Path> listing = Files.list(directory)) {
      return listing.map(file -> file.getFileName().toString()).collect(Collectors.toList());
    }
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
