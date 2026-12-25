package org.testng.reporters;

import static java.util.Objects.requireNonNull;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static test.TestHelper.createRandomDirectory;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.assertj.core.api.SoftAssertions;
import org.testng.IResultMap;
import org.testng.ISuite;
import org.testng.ITestClass;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.TestNG;
import org.testng.annotations.CustomAttribute;
import org.testng.annotations.Test;
import org.testng.internal.result.TestResult;
import org.testng.reporters.samples.PassingSample;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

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

  @Test(description = "GITHUB-4007")
  public void aDefaultRunWritesTheStyleSheetThatThePagesLinkTo() throws IOException {
    Path output = createRandomDirectory();

    runWithDefaultListeners(output);

    Path page = output.resolve("suite").resolve("first.html");
    assertThat(page).content().contains("<link href=\"../testng.css\"");
    try (InputStream resource = TestHTMLReporter.class.getResourceAsStream("/testng.css")) {
      assertThat(page.resolveSibling("../testng.css"))
          .hasBinaryContent(requireNonNull(resource).readAllBytes());
    }
  }

  @Test(description = "GITHUB-4007")
  public void aStyleSheetOfTheUserIsKept() throws IOException {
    Path output = createRandomDirectory();
    Path styleSheet = Files.writeString(output.resolve("testng.css"), "body { color: red }");

    runWithDefaultListeners(output);

    assertThat(output.resolve("suite").resolve("first.html")).exists();
    assertThat(styleSheet).hasContent("body { color: red }");
  }

  @Test(description = "GITHUB-4007")
  public void aStyleSheetThatCannotBeWrittenDoesNotStopTheRun() throws IOException {
    Path output = createRandomDirectory();
    ITestContext context = contextIn(output.resolve("missing").resolve("suite"), output);
    TestHTMLReporter reporter = new TestHTMLReporter();

    reporter.onStart(context);
    reporter.onFinish(context);

    assertThat(output.resolve("first.html")).exists();
    assertThat(output.resolve("missing")).doesNotExist();
  }

  @Test(description = "GITHUB-4007")
  public void thePageOfACustomDirectoryGetsNoFileNextToIt() throws IOException {
    Path root = createRandomDirectory();
    Path output = Files.createDirectory(root.resolve("output"));
    Path custom = Files.createDirectories(root.resolve("elsewhere").resolve("pages"));
    ITestContext context = contextIn(output.resolve("suite"), custom);
    TestHTMLReporter reporter = new TestHTMLReporter();

    reporter.onStart(context);
    reporter.onFinish(context);

    assertThat(custom.resolve("first.html")).exists();
    assertThat(custom.resolveSibling("testng.css")).doesNotExist();
    assertThat(output.resolve("testng.css")).exists();
  }

  private static void runWithDefaultListeners(Path output) {
    XmlSuite suite = new XmlSuite();
    suite.setName("suite");
    // Two tests in parallel, so that two pages look for the style sheet at the same time.
    suite.setParallel(XmlSuite.ParallelMode.TESTS);
    for (String name : List.of("first", "second")) {
      XmlTest test = new XmlTest(suite);
      test.setName(name);
      test.setXmlClasses(List.of(new XmlClass(PassingSample.class)));
    }
    TestNG testng = new TestNG();
    testng.setOutputDirectory(output.toString());
    testng.setXmlSuites(List.of(suite));
    testng.setVerbose(0);
    testng.run();
    assertThat(testng.getStatus()).isZero();
  }

  private static ITestContext contextIn(Path suiteDirectory, Path pageDirectory) {
    ISuite suite = mock(ISuite.class);
    when(suite.getOutputDirectory()).thenReturn(suiteDirectory.toString());
    IResultMap noResults = mock(IResultMap.class);
    ITestContext context = mock(ITestContext.class);
    when(context.getSuite()).thenReturn(suite);
    when(context.getName()).thenReturn("first");
    when(context.getOutputDirectory()).thenReturn(pageDirectory.toString());
    when(context.getStartInstant()).thenReturn(Instant.EPOCH);
    when(context.getEndInstant()).thenReturn(Instant.EPOCH);
    when(context.getIncludedGroups()).thenReturn(new String[0]);
    when(context.getExcludedGroups()).thenReturn(new String[0]);
    when(context.getPassedTests()).thenReturn(noResults);
    when(context.getFailedTests()).thenReturn(noResults);
    when(context.getSkippedTests()).thenReturn(noResults);
    when(context.getFailedButWithinSuccessPercentageTests()).thenReturn(noResults);
    when(context.getFailedConfigurations()).thenReturn(noResults);
    when(context.getSkippedConfigurations()).thenReturn(noResults);
    return context;
  }

  private static class ThrowingOnToString {
    @Override
    public String toString() {
      throw new IllegalStateException("Cannot calculate toString");
    }
  }
}
