package consumer;

import java.util.List;
import org.testng.Assert;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlScript;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

public class ScriptTest {
    @Test
    public void theScriptSelectsTheMethods() {
        XmlScript script = new XmlScript();
        script.setLanguage("beanshell");
        script.setExpression("groups.containsKey(\"selected\")");
        XmlTest test = new XmlTest(new XmlSuite());
        test.setXmlClasses(List.of(new XmlClass(Selected.class)));
        test.setScript(script);
        TestListenerAdapter results = new TestListenerAdapter();
        TestNG testng = new TestNG(false);
        testng.setXmlSuites(List.of(test.getSuite()));
        testng.setScriptSelectionEnabled(true);
        testng.addListener(results);
        testng.run();
        Assert.assertEquals(results.getPassedTests().size(), 1);
        Assert.assertTrue(results.getFailedTests().isEmpty());
    }

    static class Selected {
        @Test(groups = "selected")
        public void selected() {}

        @Test(groups = "other")
        public void other() {
            throw new AssertionError("The script does not select this method.");
        }
    }
}
