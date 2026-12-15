package test.reports;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.reporters.TestHTMLReporter;
import org.testng.reporters.snapshot.HtmlParameterSample;
import org.testng.reporters.snapshot.NonCloneableParameterSample;
import org.testng.reporters.snapshot.ParameterShapesSample;
import org.testng.reporters.snapshot.RenderingCountSample;
import test.SimpleBaseTest;

/**
 * What the per-test HTML page says an invocation ran with.
 *
 * <p>The page is written when the {@code <test>} finishes, so reading the parameters back off the
 * results at that point described the objects as the test left them, not as the invocation found
 * them -- while the emailable report, {@code testng-results.xml} and {@code index.html} already
 * read the snapshot taken when the invocation started. These read the file rather than the
 * reporter, since the file is what is read.
 *
 * <p>Each run registers nothing but a {@link TestHTMLReporter}, so what another built-in report
 * would render cannot be mistaken for what this one does.
 */
public class TestHTMLReporterParametersTest extends SimpleBaseTest {

  /** The parameter line of one invocation, as the page writes it. */
  private static final Pattern PARAMETERS = Pattern.compile("Parameters: ([^<]*)");

  @Test(
      description =
          "GITHUB-3817: a mutable parameter no reflective clone can copy is reported with the"
              + " value its own invocation ran with")
  public void mutableNonCloneableParameterKeepsItsInvocationTimeValue() throws IOException {
    // The data provider hands the same object to all three, and each invocation leaves it holding
    // the next one's value. Reading it at report time answered "invocation-4" three times.
    assertThat(parametersOf(runUnderTestHTMLReporter(NonCloneableParameterSample.class)))
        .containsExactlyInAnyOrder("invocation-1", "invocation-2", "invocation-3");
  }

  @Test(
      description =
          "The HTML representation of a value is unchanged: no console quoting, the word for an"
              + " absent one, and the parameters in the order the method declares them")
  public void valuesKeepTheirHtmlRepresentationAndOrder() throws IOException {
    assertThat(parametersOf(runUnderTestHTMLReporter(ParameterShapesSample.class)))
        .containsExactly("text, , 42, null, [1, 2], [a, b], shape");
  }

  @Test(description = "Parameter text is escaped, not written as active markup")
  public void parameterTextIsEscaped() throws IOException {
    String page = runUnderTestHTMLReporter(HtmlParameterSample.class);

    assertThat(page).contains("&lt;b&gt;bold&lt;/b&gt;");
    assertThat(page).contains("&lt;i&gt;italic&lt;/i&gt;");
    assertThat(page).doesNotContain("<b>bold</b>");
    assertThat(page).doesNotContain("<i>italic</i>");
  }

  @Test(description = "The page renders a parameter once, from the one snapshot")
  public void thePageRendersTheParameterOnce() throws IOException {
    int renderedBefore = RenderingCountSample.renderings();

    String page = runUnderTestHTMLReporter(RenderingCountSample.class);

    assertThat(RenderingCountSample.renderings() - renderedBefore).isEqualTo(1);
    // And the page did describe it, so a count of one cannot be a page that described nothing.
    assertThat(parametersOf(page)).containsExactly("counted");
  }

  /** The parameter line of every invocation on the page, in the order they appear. */
  private static List<String> parametersOf(String page) {
    List<String> found = new ArrayList<>();
    Matcher matcher = PARAMETERS.matcher(page);
    while (matcher.find()) {
      found.add(matcher.group(1));
    }
    return found;
  }

  private static String runUnderTestHTMLReporter(Class<?> testClass) throws IOException {
    File outputDirectory = createDirInTempDir(UUID.randomUUID().toString());
    TestNG testng = create(outputDirectory.toPath(), testClass);
    testng.addListener(new TestHTMLReporter());
    testng.run();
    return read(outputDirectory);
  }

  private static String read(File outputDirectory) throws IOException {
    List<Path> pages;
    try (Stream<Path> walk = Files.walk(outputDirectory.toPath())) {
      pages =
          walk.filter(path -> path.getFileName().toString().endsWith(".html"))
              .collect(java.util.stream.Collectors.toList());
    }
    assertThat(pages).hasSize(1);
    assertThat(pages.get(0)).isNotEmptyFile();
    return Files.readString(pages.get(0));
  }
}
