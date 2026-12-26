package org.testng.otr;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.opentest4j.reporting.tooling.core.converter.DefaultConverter;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.otr.samples.ConfigurationFailsOnRetrySample;
import org.testng.otr.samples.ConfigurationFailureSample;
import org.testng.otr.samples.IdenticalRowsSample;
import org.testng.otr.samples.OutcomesSample;
import org.testng.otr.samples.ParameterizedFactorySample;
import org.testng.otr.samples.PassSample;
import org.testng.otr.samples.RetrySample;
import org.testng.otr.samples.SuccessPercentageSample;
import org.w3c.dom.Document;

/**
 * Keeps the files of {@code src/test/resources/fixtures} the same as what the listener writes.
 * Other tools can use these files without TestNG.
 *
 * <p>Set the environment variable {@code UPDATE_OTR_FIXTURES} to {@code true} to write them again.
 */
public class FixturesTest {

  private static final Path FIXTURES = Path.of("src/test/resources/fixtures");
  private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");
  private static final String TIME = "\\d{4}-\\d\\d-\\d\\dT[0-9:.]+Z";

  @DataProvider
  public Object[][] fixtures() {
    return new Object[][] {
      {"first-attempt-success", PassSample.class},
      {"outcomes", OutcomesSample.class},
      {"configuration-failure", ConfigurationFailureSample.class},
      {"parameters-and-factory", ParameterizedFactorySample.class},
      {"retries", RetrySample.class},
      {"identical-parallel-rows", IdenticalRowsSample.class},
      {"success-percentage", SuccessPercentageSample.class},
      {"unknown-history", ConfigurationFailsOnRetrySample.class},
    };
  }

  @Test(dataProvider = "fixtures")
  public void theFixtureIsWhatTheListenerWrites(String name, Class<?> sample) throws Exception {
    TestNG testng = Report.newTestNG();
    testng.setTestClasses(new Class<?>[] {sample});
    System.setProperty(OpenTestReportListener.PARAMETERS_PROPERTY, "true");
    Report report;
    try {
      report = Report.of(testng);
    } finally {
      System.clearProperty(OpenTestReportListener.PARAMETERS_PROPERTY);
    }
    String events = normalize(Files.readString(report.eventsFile));

    Path eventsFixture = FIXTURES.resolve(name + ".events.xml");
    Path hierarchyFixture = FIXTURES.resolve(name + ".hierarchy.xml");
    if (Boolean.parseBoolean(System.getenv("UPDATE_OTR_FIXTURES"))) {
      Files.writeString(eventsFixture, events);
      new DefaultConverter().convert(eventsFixture, hierarchyFixture);
    }

    // Git can change the ends of the lines on Windows.
    assertThat(Files.readString(eventsFixture).replace("\r\n", "\n")).isEqualTo(events);
    Report fixture = Report.read(eventsFixture, report.exitCode);
    Report.assertValid(hierarchyFixture);
    // The XML serializer of the JDK can write the same document in another way.
    assertThat(parse(hierarchyFixture).isEqualNode(fixture.hierarchy)).isTrue();
  }

  /**
   * Replaces what changes from one run or one machine to the next. The order of the events stays.
   */
  private static String normalize(String events) {
    String text = events.replace("\r\n", "\n");
    text = text.replaceAll("<infrastructure>.*?<testng:run", "<infrastructure><testng:run");
    text = numbered(text, "[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}");
    // The lines of a stack trace that are not in the samples depend on the JDK and on TestNG.
    text = text.replaceAll("\n\tat (?!org\\.testng\\.otr\\.samples)[^\n]*", "");
    text = text.replaceAll("\n\t\\.\\.\\. \\d+ more", "").replaceAll("\\.java:\\d+\\)", ".java)");
    text = text.replaceAll("(samples\\.\\w+)@[0-9a-f]+", "$1@0");
    // One second for each event. The time of an attempt is that of the event that reports it.
    Matcher event =
        Pattern.compile("(?s)<e:\\w+ .*?</e:(started|reported|finished)>").matcher(text);
    Instant[] time = {START};
    return event.replaceAll(
        found -> {
          time[0] = time[0].plusSeconds(1);
          return Matcher.quoteReplacement(found.group().replaceAll(TIME, time[0].toString()));
        });
  }

  private static String numbered(String text, String uuid) {
    int[] count = {0};
    return Pattern.compile(uuid)
        .matcher(text)
        .replaceAll(found -> String.format("00000000-0000-0000-0000-%012d", ++count[0]));
  }

  private static Document parse(Path file) throws Exception {
    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
    factory.setNamespaceAware(true);
    return factory.newDocumentBuilder().parse(file.toFile());
  }

  @Test
  public void eachFileHasItsTest() throws Exception {
    try (Stream<Path> files = Files.list(FIXTURES)) {
      assertThat(
              files
                  .map(file -> file.getFileName().toString().replaceAll("\\..*", ""))
                  .filter(name -> !name.equals("README"))
                  .collect(Collectors.toSet()))
          .containsExactlyInAnyOrderElementsOf(
              Stream.of(fixtures()).map(row -> row[0].toString()).toList());
    }
  }
}
