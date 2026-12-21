package org.testng.reporters;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.assertj.core.api.SoftAssertions;
import org.testng.ITestClass;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.annotations.CustomAttribute;
import org.testng.annotations.Test;
import org.testng.internal.TestResult;

public class TestHTMLReporterTest {

  @Test(description = "GITHUB-3863")
  public void generateTableKeepsColumnsAlignedWithAndWithoutAttributes() {
    CustomAttribute attribute = mock(CustomAttribute.class);
    when(attribute.name()).thenReturn("priority");
    when(attribute.values()).thenReturn(new String[] {"high"});
    List<ITestResult> results =
        Arrays.asList(resultFor("withAttribute", attribute), resultFor("withoutAttributes"));
    StringWriter output = new StringWriter();
    TestHTMLReporter.generateTable(
        new PrintWriter(output), "title", results, "cssClass", (unusedLeft, unusedRight) -> 0);

    String[] rows = output.toString().split("<tr>");
    assertThat(rows).hasSize(5);
    SoftAssertions.assertSoftly(
        softly -> {
          softly.assertThat(rows[1]).contains("colspan='5'");
          softly.assertThat(rows[3]).contains("name: priority, value:[high]");
          softly.assertThat(rows[4].split("</td>", 3)[1].trim()).isEqualTo("<td>");
          for (int i = 3; i <= 4; i++) {
            softly
                .assertThat(rows[i].split("<td").length - 1)
                .as("Cells in row %s", i)
                .isEqualTo(5);
          }
        });
  }

  private static ITestResult resultFor(String name, CustomAttribute... attributes) {
    ITestClass testClass = mock(ITestClass.class);
    when(testClass.getName()).thenReturn("testClass");
    ITestNGMethod method = mock(ITestNGMethod.class);
    when(method.getMethodName()).thenReturn(name);
    when(method.getTestClass()).thenReturn(testClass);
    when(method.getAttributes()).thenReturn(attributes);
    return TestResult.newTestResultFor(method);
  }

  @Test(description = "GITHUB-2830")
  public void generateTableParametersToStringShouldBeFailsafe() {
    ITestClass testClass = mock(ITestClass.class);
    when(testClass.getName()).thenReturn("testClass");

    ITestNGMethod testNGMethod = mock(ITestNGMethod.class);
    when(testNGMethod.getMethodName()).thenReturn("testMethod");
    when(testNGMethod.getTestClass()).thenReturn(testClass);
    when(testNGMethod.getParameterTypes()).thenReturn(new Class<?>[] {Object.class});

    TestResult testResult = TestResult.newTestResultFor(testNGMethod);

    testResult.setParameters(new Object[] {new ThrowingOnToString()});

    List<ITestResult> tests = Collections.singletonList(testResult);

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw, true);
    TestHTMLReporter.generateTable(pw, "title", tests, "cssClass", (unusedLeft, unusedRight) -> 0);

    assertThat(sw.toString())
        .contains("Parameters: org.testng.reporters.TestHTMLReporterTest$ThrowingOnToString@");
  }

  private static class ThrowingOnToString {
    @Override
    public String toString() {
      throw new IllegalStateException("Cannot calculate toString");
    }
  }
}
