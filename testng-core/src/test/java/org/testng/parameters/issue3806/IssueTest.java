package org.testng.parameters.issue3806;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.testng.TestNG;
import org.testng.TestNGException;
import org.testng.annotations.Test;
import org.testng.parameters.samples.issue3806.CountMismatchSample;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;
import test.SimpleBaseTest;

public class IssueTest extends SimpleBaseTest {

  @Test(description = "GITHUB-3806")
  public void countMismatchErrorNamesTheParametersAnnotation() {
    XmlSuite suite = createXmlSuite("suite");
    XmlTest test = createXmlTest(suite, "test", CountMismatchSample.class);
    test.addParameter("name", "a");
    test.addParameter("extra", "b");
    TestNG testng = create(suite);

    assertThatThrownBy(testng::run)
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining("Parameter count mismatch")
        .hasMessageContaining("accepts 1 parameters but the @Parameters annotation declares 2")
        .hasMessageNotContaining("@Test");
  }
}
