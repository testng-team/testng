package testng.osgi.consumer;

import java.util.Collections;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlScript;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

/** Runs the one method of {@link NoAssertionsSampleTest} that a script selects. */
public class ScriptConsumer implements Runnable {

  @Override
  public void run() {
    XmlSuite suite = new XmlSuite();
    suite.setName("suite");
    XmlTest test = new XmlTest(suite);
    test.setName("test");
    test.setXmlClasses(Collections.singletonList(new XmlClass(NoAssertionsSampleTest.class)));
    XmlScript script = new XmlScript();
    script.setLanguage("beanshell");
    script.setExpression("method.getName().equals(\"passes\")");
    test.setScript(script);

    TestNG testng = new TestNG(false);
    testng.setVerbose(0);
    testng.setXmlSuites(Collections.singletonList(suite));
    testng.setScriptSelectionEnabled(true);
    TestListenerAdapter results = new TestListenerAdapter();
    testng.addListener(results);
    testng.run();

    if (results.getPassedTests().size() != 1 || !results.getFailedTests().isEmpty()) {
      throw new IllegalStateException(
          "expected only passes to run: " + results.getPassedTests() + results.getFailedTests());
    }
  }
}
