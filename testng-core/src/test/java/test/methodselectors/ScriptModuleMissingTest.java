package test.methodselectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.TestNGException;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.internal.RuntimeBehavior;
import org.testng.xml.XmlScript;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;
import test.SimpleBaseTest;

/**
 * GITHUB-3746. The {@code testng-script} artifact is not on the class path of this module. Its own
 * tests cover the runs that have it.
 */
public class ScriptModuleMissingTest extends SimpleBaseTest {

  @BeforeClass
  public void theModuleIsMissing() {
    assertThatThrownBy(() -> Class.forName("org.testng.script.internal.ScriptEngineSelectors"))
        .isInstanceOf(ClassNotFoundException.class);
  }

  @DataProvider
  public Object[][] settings() {
    return new Object[][] {
      {false, RuntimeBehavior.SCRIPT_SELECTION_ENABLED},
      {true, "org.testng:testng-script is missing"},
    };
  }

  /** The opt-in comes first: without it, the error does not ask for the artifact. */
  @Test(dataProvider = "settings")
  public void aScriptFailsTheRun(boolean enabled, String message) {
    XmlSuite suite = createXmlSuite("suite");
    XmlTest test = createXmlTest(suite, "test", SampleTest.class);
    XmlScript script = new XmlScript();
    script.setLanguage("beanshell");
    script.setExpression("true");
    test.setScript(script);
    TestNG testng = create(suite);
    testng.setScriptSelectionEnabled(enabled);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);

    assertThatThrownBy(testng::run)
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining(message);
    assertThat(listener.getPassedTests()).isEmpty();
    assertThat(suite.toXml()).contains("<script language=\"beanshell\">");
  }

  @Test
  public void aSuiteWithoutAScriptRunsWithScriptSelectionOn() {
    TestNG testng = create(SampleTest.class);
    testng.setGroups("test1");
    testng.setScriptSelectionEnabled(true);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    testng.run();

    assertThat(listener.getPassedTests())
        .extracting(result -> result.getName())
        .containsExactly("test1");
  }
}
