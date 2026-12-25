package org.testng.parameters.issue4025;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.TestNGException;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.parameters.samples.issue4025.InjectedTypeSamples;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;
import test.SimpleBaseTest;

public class IssueTest extends SimpleBaseTest {

  @DataProvider
  public Object[][] rejected() {
    return new Object[][] {
      {InjectedTypeSamples.NameForTheOtherParameter.class, "java.lang.reflect.Method"},
      {InjectedTypeSamples.NameForEachParameter.class, "org.testng.ITestContext"},
      {InjectedTypeSamples.TakesXmlTest.class, "org.testng.xml.XmlTest"},
      {InjectedTypeSamples.TakesResult.class, "org.testng.ITestResult"},
      {InjectedTypeSamples.TakesArray.class, "java.lang.Object[]"},
      {InjectedTypeSamples.TakesTwo.class, "org.testng.ITestContext, java.lang.reflect.Method"},
    };
  }

  @Test(description = "GITHUB-4025", dataProvider = "rejected")
  public void theErrorNamesTheTypeThatAConstructorCannotTake(Class<?> sample, String types) {
    XmlSuite suite = createXmlSuite("suite");
    XmlTest test = createXmlTest(suite, "test", sample);
    test.addParameter("p", "a");
    TestNG testng = create(suite);

    assertThatThrownBy(testng::run)
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining("does not inject " + types + " into a constructor")
        .hasMessageContaining(sample.getName())
        .hasMessageContaining("Depending on the parameter type");
  }

  @DataProvider
  public Object[][] factories() {
    return new Object[][] {
      {InjectedTypeSamples.FactoryWithAMethodInTheRow.class},
      {InjectedTypeSamples.FactoryWithParameters.class},
    };
  }

  @Test(description = "GITHUB-4025", dataProvider = "factories")
  public void aFactoryConstructorCanTakeAMethodFromItsRow(Class<?> sample) {
    TestNG testng = create(sample);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);

    testng.run();

    assertThat(listener.getPassedTests()).hasSize(1);
    assertThat(listener.getFailedTests()).isEmpty();
  }
}
