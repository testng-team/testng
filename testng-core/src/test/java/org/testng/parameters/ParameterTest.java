package org.testng.parameters;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.testng.ISuite;
import org.testng.ISuiteListener;
import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.TestNGException;
import org.testng.annotations.Test;
import org.testng.parameters.samples.BeforeWithParameterSample;
import org.testng.parameters.samples.EnumParameterSample;
import org.testng.parameters.samples.Issue1061Sample;
import org.testng.parameters.samples.Issue1554TestClassSample;
import org.testng.parameters.samples.Issue3807Sample;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;
import test.InvokedMethodNameListener;
import test.SimpleBaseTest;

public class ParameterTest extends SimpleBaseTest {

  @Test
  public void stringSingle() {
    XmlSuite suite = createXmlSuite("stringSingle");
    XmlTest test = createXmlTest(suite, "Before with parameter sample", ParameterSample.class);
    test.addParameter("first-name", "Cedric");

    TestNG tng = create(suite);

    InvokedMethodNameListener listener = new InvokedMethodNameListener();
    tng.addListener(listener);

    tng.run();

    assertThat(listener.getFailedMethodNames()).isEmpty();
    assertThat(listener.getSkippedMethodNames()).isEmpty();
    assertThat(listener.getSucceedMethodNames())
        .containsExactly(
            "beforeTest(Cedric)", "testNonExistentParameter(null)",
            "beforeTest(Cedric)", "testSingleString(Cedric)");
  }

  @Test
  public void beforeMethodWithParameters() {
    XmlSuite suite = createXmlSuite("beforeMethodWithParameters");
    XmlTest test =
        createXmlTest(suite, "Before with parameter sample", BeforeWithParameterSample.class);
    test.addParameter("parameter", "parameter value");

    TestNG tng = create(suite);

    InvokedMethodNameListener listener = new InvokedMethodNameListener();
    tng.addListener(listener);

    tng.run();

    assertThat(listener.getFailedMethodNames()).isEmpty();
    assertThat(listener.getSkippedMethodNames()).isEmpty();
    assertThat(listener.getSucceedMethodNames())
        .containsExactly("beforeMethod(parameter value)", "testExample(abc,def)");
  }

  @Test
  public void enumParameters() {
    XmlSuite suite = createXmlSuite("enumParameters");
    XmlTest test = createXmlTest(suite, "Enum parameter sample", EnumParameterSample.class);
    test.addParameter("parameter", "VALUE_1");

    TestNG tng = create(suite);

    InvokedMethodNameListener listener = new InvokedMethodNameListener();
    tng.addListener(listener);

    tng.run();

    assertThat(listener.getFailedMethodNames()).isEmpty();
    assertThat(listener.getSkippedMethodNames()).isEmpty();
    assertThat(listener.getSucceedMethodNames()).containsExactly("testMethod(VALUE_1)");
  }

  @Test(description = "GITHUB-1105: Test skipped instead failed if incorrect enum value")
  public void invalidEnumParameters() {
    XmlSuite suite = createXmlSuite("enumParameters");
    XmlTest test = createXmlTest(suite, "Enum parameter sample", EnumParameterSample.class);
    test.addParameter("parameter", "INVALID_VALUE");

    TestNG tng = create(suite);

    InvokedMethodNameListener listener = new InvokedMethodNameListener();
    tng.addListener(listener);

    tng.run();

    assertThat(listener.getSucceedMethodNames()).isEmpty();
    assertThat(listener.getSkippedMethodNames()).isEmpty();
    assertThat(listener.getFailedBeforeInvocationMethodNames()).containsExactly("testMethod");
    Throwable exception = listener.getResult("testMethod").getThrowable();
    assertThat(exception)
        .isInstanceOf(TestNGException.class)
        .hasCauseInstanceOf(IllegalArgumentException.class);
  }

  @Test(description = "GITHUB-1061")
  public void testNativeInjection() {
    TestNG testng = create(Issue1061Sample.class);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    testng.run();
    assertThat(listener.getFailedTests().size()).isEqualTo(2);
    String[] expectedMsgs =
        new String[] {
          "Method org.testng.parameters.samples.Issue1061Sample.test() didn't finish within the time-out 1000",
          "Method org.testng.parameters.samples.Issue1061Sample.test() didn't finish within the time-out 3000"
        };
    List<String> actualMsgs = new ArrayList<>();
    for (ITestResult result : listener.getFailedTests()) {
      actualMsgs.add(result.getThrowable().getMessage());
    }
    assertThat(actualMsgs).containsExactlyInAnyOrder(expectedMsgs);
  }

  @Test(description = "GITHUB-1554")
  public void testNativeInjectionAndParamsInjection() {
    XmlSuite suite = createXmlSuite("suite");
    XmlTest test = createXmlTest(suite, "test", Issue1554TestClassSample.class);
    Map<String, String> params = new HashMap<>();
    params.put("browser", "chrome");
    test.setParameters(params);
    TestNG testng = create(suite);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    testng.run();
    assertThat(listener.getPassedTests().isEmpty()).isFalse();
  }

  @Test(description = "GITHUB-581")
  public void ensureParametersSpecifiedInsideSuiteFilesTagAreIgnored() {
    TestNG testng = create();
    testng.setTestSuites(
        Collections.singletonList("src/test/resources/parametertest/issue_581/parent_suite.xml"));
    Map<String, Map<String, String>> actualParameters = new HashMap<>();
    testng.addListener(
        new ISuiteListener() {
          @Override
          public void onStart(ISuite suite) {
            actualParameters.put(suite.getName(), suite.getXmlSuite().getAllParameters());
          }
        });
    testng.run();
    actualParameters.values().forEach(each -> assertThat(each).isEmpty());
  }

  @Test(description = "GITHUB-3807")
  public void constructorThatCannotTakeTheParameterValueFailsTheRun() {
    XmlSuite suite = createXmlSuite("suite");
    XmlTest test = createXmlTest(suite, "test", Issue3807Sample.class);
    test.addParameter("p", "null");
    TestNG tng = create(suite);
    TestListenerAdapter listener = new TestListenerAdapter();
    tng.addListener(listener);

    assertThatThrownBy(tng::run)
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining(
            "An error occurred while instantiating class " + Issue3807Sample.class.getName())
        .hasCauseInstanceOf(IllegalArgumentException.class);
    assertThat(listener.getPassedTests()).isEmpty();
  }
}
