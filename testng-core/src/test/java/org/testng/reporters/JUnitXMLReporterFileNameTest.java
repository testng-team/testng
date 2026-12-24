package org.testng.reporters;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.testng.SkipException;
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
  public void aSpellingWithADotKeepsItsNamesWhenTheFirstRunCreatesTheDirectory() throws Exception {
    Path output = TestHelper.createRandomDirectory().resolve("missing").resolve(".");
    JUnitXMLReporter shared = new JUnitXMLReporter();

    run(output, shared, suite("S", "T"));
    run(output, shared, suite("S", "T"));

    assertThat(reportedTests(output.resolve("S"))).containsExactly("T", "T");
  }

  @Test(description = "GITHUB-3841")
  public void twoSpellingsOfOneOutputDirectoryShareTheFileNames() throws Exception {
    Path output = TestHelper.createRandomDirectory();
    JUnitXMLReporter shared = new JUnitXMLReporter();

    run(output, shared, suite("S", "T"));
    run(output.resolve("."), shared, suite("S", "T"));

    assertThat(reportedTests(output.resolve("S"))).containsExactly("T", "T");
  }

  @Test
  public void aSymbolicLinkToTheOutputDirectorySharesTheFileNames() throws Exception {
    Path parent = TestHelper.createRandomDirectory();
    // The first run creates the directory, so its path is not on the disk before.
    Path output = parent.resolve("output");
    Path link = parent.resolve("link");
    JUnitXMLReporter shared = new JUnitXMLReporter();

    run(output, shared, suite("S", "T"));
    try {
      Files.createSymbolicLink(link, output);
    } catch (IOException | UnsupportedOperationException e) {
      throw new SkipException("This account cannot create a symbolic link", e);
    }
    run(link, shared, suite("S", "T"));

    assertThat(reportedTests(output.resolve("S"))).containsExactly("T", "T");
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
