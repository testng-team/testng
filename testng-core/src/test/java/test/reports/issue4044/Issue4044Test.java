package test.reports.issue4044;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.testng.ITestResult;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import test.SimpleBaseTest;
import test.TestHelper;
import test.reports.issue4044.MaskingListener.Event;

/** A listener can hide a parameter from the reports, without a place among the listeners. */
public class Issue4044Test extends SimpleBaseTest {

  @DataProvider
  public Object[][] maskings() {
    Consumer<ITestResult> replaceAll =
        result ->
            result.setParameters(new Object[] {result.getParameters()[0], MaskingListener.MASK});
    Consumer<ITestResult> replaceOne = result -> result.getParameters()[1] = MaskingListener.MASK;
    List<Object[]> rows = new ArrayList<>();
    for (Event event : Event.values()) {
      rows.add(new Object[] {event, "setParameters", replaceAll});
      rows.add(new Object[] {event, "the array of the result", replaceOne});
    }
    return rows.toArray(new Object[0][]);
  }

  @Test(
      dataProvider = "maskings",
      description = "GITHUB-4044: the reports of a default run show the value that a listener set")
  public void theReportsShowTheValueThatAListenerSet(
      Event event, String way, Consumer<ITestResult> mask) throws IOException {
    Path output = TestHelper.createRandomDirectory();
    TestNG testng = createTests(output, "masked", LoginSample.class);
    testng.setUseDefaultListeners(true);
    testng.addListener(new MaskingListener(event, mask));

    testng.run();

    assertThat(testng.getStatus()).isZero();
    assertThat(reportsWith(LoginSample.PASSWORD, output)).isEmpty();
    // The reports list the invocation, with the value that nobody replaced.
    for (String expected : List.of(MaskingListener.MASK, "a-visible-user")) {
      assertThat(reportsWith(expected, output))
          .contains("index.html", "emailable-report.html", "testng-results.xml")
          .anyMatch(name -> name.startsWith("masked"));
    }
  }

  /**
   * The HTML and XML files under {@code output} that contain {@code text}, by their relative path.
   */
  private static List<String> reportsWith(String text, Path output) throws IOException {
    List<String> names = new ArrayList<>();
    try (Stream<Path> files = Files.walk(output)) {
      for (Path file : files.filter(Issue4044Test::isReport).toList()) {
        if (Files.readString(file).contains(text)) {
          names.add(output.relativize(file).toString());
        }
      }
    }
    return names;
  }

  private static boolean isReport(Path file) {
    String name = file.toString();
    return name.endsWith(".html") || name.endsWith(".xml");
  }
}
