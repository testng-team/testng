package org.testng.script;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import org.testng.IFactoryInstance;
import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.TestNGException;
import org.testng.annotations.Test;
import org.testng.reporters.FailedReporter;
import org.testng.script.samples.PassAndFailSample;
import org.testng.xml.XmlScript;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;
import org.testng.xml.internal.Parser;
import test.SimpleBaseTest;

/** Runs suite files that hold a script. */
public class ScriptSuiteFileTest extends SimpleBaseTest {

  @Test(description = "GITHUB-1668")
  public void ensureNoExceptionsAreRaisedWhenMethodSelectorsDefinedAtSuiteLevel()
      throws IOException {
    List<XmlSuite> suites = new Parser("src/test/resources/xml/issue1668.xml").parseToList();
    run(suites);
    // Trigger a call to "toXml()" to ensure that there is no exception raised.
    assertThat(suites.get(0).toXml()).isNotEmpty();
  }

  @Test(description = "GITHUB-1674")
  public void ensureSuiteLevelBeanshellIsAppliedToAllTests() throws IOException {
    List<XmlSuite> suites = new Parser("src/test/resources/xml/issue1674.xml").parseToList();
    assertThat(suites.get(0).getTests()).allMatch(test -> test.getMethodSelectors().isEmpty());

    PrintStream current = System.out;
    ByteArrayOutputStream stream = new ByteArrayOutputStream();
    System.setOut(new PrintStream(stream, true, StandardCharsets.UTF_8));
    try {
      run(suites);
    } finally {
      System.setOut(current);
    }

    assertThat(suites.get(0).getTests()).allMatch(test -> test.getMethodSelectors().size() == 1);
    // The script prints the name of each test that it is asked about.
    assertThat(stream.toString(StandardCharsets.UTF_8)).contains("[rajni]", "[kamal]", "[mgr]");
  }

  /**
   * A script replaces the include and exclude tags. {@code FailedReporter} copies the script of the
   * source suite into the suite that it writes. So the {@code factory-instances} filter must apply
   * to a suite with a script too.
   */
  @Test(description = "GITHUB-3111")
  public void factoryInstancesAreHonouredUnderAScriptMethodSelector() throws IOException {
    TestListenerAdapter listener =
        run(new Parser("src/test/resources/xml/factory-instances-with-script.xml").parseToList());

    assertThat(listener.getPassedTests())
        .extracting(
            result ->
                result.getMethod().getFactoryInstance().map(IFactoryInstance::getIndex).orElse(-1))
        .containsExactlyInAnyOrder(1, 3);
  }

  @Test(description = "GITHUB-3746")
  public void failedSuiteKeepsTheScriptAndNeedsTheOptIn() throws IOException {
    Path output = createDirInTempDir("script-failed-suite").toPath();
    XmlSuite suite = createXmlSuite("suite");
    XmlTest test = createXmlTest(suite, "test", PassAndFailSample.class);
    XmlScript script = new XmlScript();
    script.setLanguage("beanshell");
    script.setExpression("groups.containsKey(\"selected\")");
    test.setScript(script);
    TestNG first = create(suite);
    first.setOutputDirectory(output.toString());
    first.setScriptSelectionEnabled(true);
    first.addListener(new FailedReporter());
    first.run();

    String failedSuite = output.resolve(FailedReporter.TESTNG_FAILED_XML).toString();
    List<XmlSuite> suites = new Parser(failedSuite).parseToList();
    assertThat(suites.get(0).getTests().get(0).getScript())
        .usingRecursiveComparison()
        .isEqualTo(script);
    TestNG disabled = create(suites.get(0));
    assertThatThrownBy(disabled::run)
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining("Script-based method selection is disabled");

    TestListenerAdapter rerun = run(new Parser(failedSuite).parseToList());
    assertThat(rerun.getFailedTests()).extracting(ITestResult::getName).contains("fails");
    assertThat(rerun.getPassedTests())
        .extracting(ITestResult::getName)
        .doesNotContain("notSelected");
  }

  private static TestListenerAdapter run(List<XmlSuite> suites) {
    TestNG testng = create(suites);
    testng.setScriptSelectionEnabled(true);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    testng.run();
    return listener;
  }
}
