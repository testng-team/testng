package org.testng.script;

import static org.assertj.core.api.Assertions.assertThat;

import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.xml.XmlScript;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;
import test.SimpleBaseTest;
import test.methodselectors.SampleTest;

public class ScriptTest extends SimpleBaseTest {

  @DataProvider
  public static Object[][] dataProvider() {
    return new Object[][] {
      {"beanshell", "groups.\n     containsKey   \t    (\"test1\")", "test1"},
      {"groovy", "groups.\n     containsKey   \t    (\"test2\")", "test2"},
    };
  }

  @Test(dataProvider = "dataProvider")
  public void onlyTheGroupOfTheScriptRuns(String language, String expression, String passed) {
    XmlSuite suite = createXmlSuite("suite");
    XmlTest test = createXmlTest(suite, "test", SampleTest.class);
    XmlScript script = new XmlScript();
    script.setLanguage(language);
    script.setExpression(expression);
    test.setScript(script);
    TestNG testng = create(suite);
    testng.setScriptSelectionEnabled(true);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    testng.run();

    assertThat(listener.getPassedTests()).extracting(ITestResult::getName).containsExactly(passed);
    assertThat(listener.getFailedTests()).isEmpty();
  }
}
