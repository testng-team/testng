package org.testng.otr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.assertj.core.api.Assertions.tuple;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.opentest4j.reporting.tooling.core.htmlreport.DefaultHtmlReportWriter;
import org.testng.ITestListener;
import org.testng.ITestResult;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.otr.Report.Node;
import org.testng.otr.samples.ConfigurationFailsOnRetrySample;
import org.testng.otr.samples.ConfigurationFailureSample;
import org.testng.otr.samples.CyclicCausesSample;
import org.testng.otr.samples.HostileValuesSample;
import org.testng.otr.samples.IdenticalRowsSample;
import org.testng.otr.samples.LostRetryThenNewInvocationSample;
import org.testng.otr.samples.ManyIdenticalRowsSample;
import org.testng.otr.samples.OutcomesSample;
import org.testng.otr.samples.ParameterizedFactorySample;
import org.testng.otr.samples.PassSample;
import org.testng.otr.samples.PooledRetrySample;
import org.testng.otr.samples.PooledSuccessPercentageSample;
import org.testng.otr.samples.RetrySample;
import org.testng.otr.samples.RowGoneOnRetrySample;
import org.testng.otr.samples.SuccessPercentageSample;
import org.testng.otr.samples.TimeOutSample;
import org.testng.xml.XmlSuite;
import org.w3c.dom.Element;

/** What a report says about real runs of TestNG. {@link Report} validates and converts each one. */
public class ConformanceTest {

  @Test
  public void firstAttemptPasses() throws Exception {
    Report report = Report.of(PassSample.class);

    assertThat(report.nodes())
        .extracting(Node::kind, Node::status)
        .containsExactly(
            tuple("SUITE", null),
            tuple("TEST", null),
            tuple("CLASS", null),
            tuple("INVOCATION", "SUCCESSFUL"));
    Node test = report.node("passes");
    assertOutcome(test, "SUCCESS", 1, false);
    assertThat(test.all(Report.CORE, "tag"))
        .extracting(Element::getTextContent)
        .containsExactly("checkout", "smoke");
    assertThat(test.metadata("invocation", "description")).isEqualTo("The total has the taxes");
    assertThat(test.all(Report.TESTNG, "value"))
        .extracting(Element::getTextContent)
        .containsExactlyInAnyOrder("SHOP-12", "SHOP-12/AC1", "SHOP-12/AC2");
    assertThat(test.metadata("invocation", "rowIndex")).isNull();
    assertThat(test.metadata("policy", "successPercentage")).isNull();
    assertThat(test.all(Report.JAVA, "methodSource"))
        .singleElement()
        .satisfies(
            source -> {
              assertThat(source.getAttribute("className")).isEqualTo(PassSample.class.getName());
              assertThat(source.getAttribute("methodName")).isEqualTo("passes");
            });
    assertThat(Duration.parse(test.element.getAttribute("duration")).isNegative()).isFalse();
  }

  @Test
  public void eachOutcomeKeepsItsStatusAndItsException() throws Exception {
    Report report = Report.of(OutcomesSample.class);

    assertThat(report.standardCounts())
        .containsOnly(entry("FAILED", 2L), entry("SKIPPED", 2L), entry("SUCCESSFUL", 1L));
    assertThat(throwableOf(report.node("assertionFails")))
        .satisfies(
            throwable -> {
              assertThat(throwable.getAttribute("type")).isEqualTo("java.lang.AssertionError");
              assertThat(throwable.getAttribute("assertionError")).isEqualTo("true");
              assertThat(throwable.getTextContent()).contains("expected 3 but was 4");
            });
    assertThat(throwableOf(report.node("codeFails")).getAttribute("assertionError"))
        .isEqualTo("false");

    assertThat(report.node("skipsItself").all(Report.TESTNG, "skipCause")).isEmpty();
    assertThat(report.node("dependencyFails").all(Report.TESTNG, "skipCause"))
        .extracting(
            cause -> cause.getAttribute("method"), cause -> cause.getAttribute("configuration"))
        .containsExactly(tuple(OutcomesSample.class.getName() + ".assertionFails", "false"));

    Node expected = report.node("throwsTheExpectedException");
    assertThat(expected.outcome("passedWithThrowable"))
        .isEqualTo(IllegalArgumentException.class.getName());
    assertThat(expected.all(Report.JAVA, "throwable")).isEmpty();
  }

  @Test
  public void configurationFailureIsNotATestFailure() throws Exception {
    Report report = Report.of(ConfigurationFailureSample.class);

    Node configuration = report.node("connect");
    assertThat(configuration.kind()).isEqualTo("CONFIGURATION");
    assertThat(configuration.status()).isEqualTo("ERRORED");
    assertThat(configuration.metadata("configuration", "type")).isEqualTo("BEFORE_CLASS");
    assertThat(throwableOf(configuration).getTextContent()).contains("no database");
    assertThat(report.invocations())
        .hasSize(2)
        .allSatisfy(
            skipped -> {
              assertThat(skipped.status()).isEqualTo("SKIPPED");
              assertOutcome(skipped, "SKIP", 1, false);
              assertThat(skipped.all(Report.TESTNG, "skipCause"))
                  .extracting(
                      cause -> cause.getAttribute("method"),
                      cause -> cause.getAttribute("configuration"))
                  .containsExactly(
                      tuple(ConfigurationFailureSample.class.getName() + ".connect", "true"));
            });
    assertThat(report.nodes("TEST").get(0).all(Report.TESTNG, "configurations"))
        .singleElement()
        .satisfies(
            counts -> {
              assertThat(counts.getAttribute("failed")).isEqualTo("1");
              assertThat(counts.getAttribute("passed")).isEqualTo("0");
            });
  }

  @Test
  public void factoryAndDataProviderIndexesTellTheInvocationsApart() throws Exception {
    Report report = Report.of(ParameterizedFactorySample.class);

    assertThat(report.invocations())
        .extracting(
            node -> node.metadata("invocation", "factoryIndex"),
            node -> node.metadata("invocation", "rowIndex"),
            node -> node.metadata("invocation", "dataProvider"),
            Node::status)
        .containsExactlyInAnyOrder(
            tuple("0", "0", "amounts", "SUCCESSFUL"),
            tuple("0", "1", "amounts", "SUCCESSFUL"),
            tuple("1", "0", "amounts", "SUCCESSFUL"),
            tuple("1", "1", "amounts", "SUCCESSFUL"));
    // The values can be secrets, so they need an explicit option.
    assertThat(Files.readString(report.eventsFile)).doesNotContain("core:data", "\"two\"", ">two<");
  }

  @Test
  public void anOptionAddsTheValuesOfTheParameters() throws Exception {
    Report report = withParameters(ParameterizedFactorySample.class);

    assertThat(report.invocations())
        .extracting(
            node -> node.all(Report.CORE, "entry").stream().map(Element::getTextContent).toList())
        .containsOnly(List.of("1", "one"), List.of("2", "two"));
  }

  /** Another listener can hide a value, also at the end of the test. The report has its value. */
  @Test
  public void aValueThatAListenerHidesStaysHidden() throws Exception {
    TestNG testng = Report.newTestNG();
    testng.setTestClasses(new Class<?>[] {ParameterizedFactorySample.class});
    testng.addListener(
        new ITestListener() {
          @Override
          public void onTestSuccess(ITestResult result) {
            result.setParameters(new Object[] {"***", "***"});
          }
        });
    Report report = withParameters(testng);

    assertThat(report.invocations())
        .extracting(
            node -> node.all(Report.CORE, "entry").stream().map(Element::getTextContent).toList())
        .containsOnly(List.of("***", "***"));
  }

  @Test
  public void hostileValuesDoNotBreakTheFile() throws Exception {
    Report report = withParameters(HostileValuesSample.class);

    assertThat(report.exitCode).isEqualTo(1);
    assertThat(report.standardCounts()).containsOnly(entry("SUCCESSFUL", 5L), entry("FAILED", 2L));
    List<String> values =
        report.invocations().stream()
            .filter(node -> node.name().equals("parameter"))
            .map(node -> node.all(Report.CORE, "entry").get(0).getTextContent())
            .toList();
    assertThat(values.get(0)).contains("toString() threw java.lang.IllegalStateException");
    assertThat(values.get(1)).isEqualTo("null");
    assertThat(values.get(2)).isEqualTo("[1, 2]");
    assertThat(values.get(3)).startsWith("<&\"]]>");
    assertThat(values.get(4)).hasSizeLessThan(600).endsWith("(truncated)");
    assertThat(throwableOf(report.node("message")).getTextContent()).contains("]]>", "<a>");
    assertThat(throwableOf(report.node("brokenException")).getTextContent())
        .contains("BrokenException", "could not be printed");
  }

  @Test
  public void retriesAreAttemptsOfOneInvocation() throws Exception {
    Report report = Report.of(RetrySample.class);

    // One invocation passed and one failed. No attempt counts as a skipped test.
    assertThat(report.standardCounts()).containsOnly(entry("SUCCESSFUL", 1L), entry("FAILED", 1L));
    assertOutcome(report.node("recovers"), "SUCCESS", 2, true);
    assertOutcome(report.node("neverPasses"), "FAILURE", 2, false);
    List<Element> attempts = report.node("recovers").attempts();
    assertThat(attempts)
        .extracting(
            attempt -> attempt.getAttribute("number"),
            attempt -> attempt.getAttribute("status"),
            attempt -> attempt.getAttribute("retried"))
        .containsExactly(tuple("1", "FAILURE", "true"), tuple("2", "SUCCESS", "false"));
    assertThat(attempts.get(0).getTextContent()).contains("AssertionError: first attempt");
    assertThat(attempts)
        .extracting(attempt -> attempt.getAttribute("resultId"))
        .doesNotHaveDuplicates();
  }

  /** The target contract: two logical passes, three attempts, one recovery, no skipped test. */
  @Test
  public void identicalParallelRowsKeepTheirOwnAttempts() throws Exception {
    Report report = withParameters(IdenticalRowsSample.class);

    assertThat(report.standardCounts()).containsOnly(entry("SUCCESSFUL", 2L));
    assertThat(report.invocations())
        .extracting(
            Node::name,
            node -> node.all(Report.CORE, "entry").get(0).getTextContent(),
            node -> node.metadata("invocation", "rowIndex"),
            node -> node.outcome("attempts"),
            node -> node.outcome("recovered"))
        .containsExactlyInAnyOrder(
            tuple("test", "row", "0", "1", "false"), tuple("test", "row", "1", "2", "true"));
  }

  @Test
  public void manyIdenticalParallelRowsKeepTheirOwnAttempts() throws Exception {
    Report report = Report.of(ManyIdenticalRowsSample.class);

    assertThat(report.invocations())
        .hasSize(ManyIdenticalRowsSample.ROWS)
        .allSatisfy(
            node -> {
              int row = Integer.parseInt(node.metadata("invocation", "rowIndex"));
              assertOutcome(node, "SUCCESS", row % 3 + 1, row % 3 > 0);
            });
  }

  @Test
  public void parallelMethodsAndInstancesKeepTheTree() throws Exception {
    TestNG testng = Report.newTestNG();
    testng.setTestClasses(
        new Class<?>[] {
          OutcomesSample.class,
          PassSample.class,
          ParameterizedFactorySample.class,
          RetrySample.class,
          PooledRetrySample.class
        });
    testng.setParallel(XmlSuite.ParallelMode.METHODS);
    testng.setThreadCount(8);
    Report report = Report.of(testng);

    Map<String, Long> perClass =
        report.nodes("CLASS").stream()
            .collect(
                Collectors.toMap(
                    node -> node.name().substring(node.name().lastIndexOf('.') + 1),
                    node -> (long) node.all("*", "child").size()));
    assertThat(perClass)
        .containsOnly(
            entry("OutcomesSample", 5L),
            entry("PassSample", 1L),
            entry("ParameterizedFactorySample", 4L),
            entry("RetrySample", 2L),
            entry("PooledRetrySample", 8L));
    assertThat(report.invocations())
        .filteredOn(node -> "true".equals(node.outcome("recovered")))
        .hasSize(2);
  }

  @Test
  public void acceptedFailuresAreFailuresAndNameThePolicy() throws Exception {
    Report report = Report.of(SuccessPercentageSample.class);

    assertThat(report.invocations())
        .hasSize(4)
        .allSatisfy(
            node -> {
              assertThat(node.metadata("policy", "successPercentage")).isEqualTo("50");
              assertThat(node.metadata("policy", "invocationCount")).isEqualTo("4");
            });
    assertThat(report.invocations())
        .extracting(Node::status, node -> node.outcome("status"))
        .containsExactlyInAnyOrder(
            tuple("SUCCESSFUL", "SUCCESS"),
            tuple("SUCCESSFUL", "SUCCESS"),
            tuple("FAILED", "SUCCESS_PERCENTAGE_FAILURE"),
            tuple("FAILED", "SUCCESS_PERCENTAGE_FAILURE"));
  }

  @Test
  public void timeOutsEndTheInvocationThatTheyStop() throws Exception {
    Report report = Report.of(TimeOutSample.class);

    assertThat(report.invocations())
        .hasSize(3)
        .allSatisfy(
            node -> {
              assertThat(node.status()).isEqualTo("FAILED");
              assertThat(node.outcome("timedOut")).isEqualTo("true");
              assertOutcome(node, "FAILURE", 1, false);
            });
  }

  /**
   * A limit of the API. TestNG reports the skipped retry without the index of its row. So the
   * report cannot link it to the first attempt, and says that it does not know.
   */
  @Test
  public void aSkippedRetryOfARowHasNoKnownHistory() throws Exception {
    Report report = Report.of(ConfigurationFailsOnRetrySample.class);

    assertThat(report.invocations())
        .extracting(
            node -> node.metadata("invocation", "rowIndex"),
            Node::status,
            node -> node.outcome("history"),
            node -> node.outcome("attempts"),
            node -> node.attempts().size())
        .containsExactlyInAnyOrder(
            tuple("0", null, "UNAVAILABLE", null, 1),
            tuple(null, "SKIPPED", "UNAVAILABLE", null, 1));
  }

  /** The same limit: TestNG cannot build the row again, and reports a result without its index. */
  @Test
  public void aRetryWithoutItsRowHasNoKnownHistory() throws Exception {
    Report report = Report.of(RowGoneOnRetrySample.class);

    assertThat(report.invocations())
        .extracting(
            node -> node.metadata("invocation", "rowIndex"),
            node -> node.outcome("history"),
            node -> node.outcome("attempts"),
            Node::status)
        .containsExactly(
            tuple("0", "COMPLETE", "1", "SUCCESSFUL"),
            tuple("1", "UNAVAILABLE", null, null),
            tuple(null, "UNAVAILABLE", null, "SKIPPED"));
  }

  /** The second invocation has the key of the retry that never came. It must not look like it. */
  @Test
  public void aNewInvocationIsNotTheRetryThatNeverCame() throws Exception {
    Report report = Report.of(LostRetryThenNewInvocationSample.class);

    assertThat(report.invocations())
        .extracting(
            node -> node.metadata("invocation", "rowIndex"),
            Node::status,
            node -> node.outcome("history"),
            node -> node.outcome("recovered"),
            node -> node.attempts().size())
        .containsExactly(
            tuple("0", null, "UNAVAILABLE", null, 1),
            tuple(null, "SKIPPED", "UNAVAILABLE", null, 1),
            tuple("0", "SUCCESSFUL", "UNAVAILABLE", null, 1));
  }

  /**
   * A limit of the API. On a pool, each invocation has a copy of the method whose invocationCount
   * is 1. So the report has the percentage, and no count. It cannot tell that the count is missing.
   */
  @Test
  public void thePolicyOfAPooledInvocationHasNoCount() throws Exception {
    Report report = Report.of(PooledSuccessPercentageSample.class);

    assertThat(report.invocations())
        .extracting(
            Node::status,
            node -> node.metadata("policy", "successPercentage"),
            node -> node.metadata("policy", "invocationCount"))
        .containsExactlyInAnyOrder(
            tuple("SUCCESSFUL", "50", null),
            tuple("SUCCESSFUL", "50", null),
            tuple("FAILED", "50", null),
            tuple("FAILED", "50", null));
    assertThat(report.invocations())
        .filteredOn(node -> "FAILED".equals(node.status()))
        .extracting(node -> node.outcome("status"))
        .containsOnly("SUCCESS_PERCENTAGE_FAILURE");
  }

  @Test(timeOut = 30_000)
  public void causesThatNeverEndDoNotBlockTheRun() throws Exception {
    Report report = Report.of(CyclicCausesSample.class);

    assertThat(report.invocations())
        .extracting(Node::name, node -> node.outcome("status"), node -> node.outcome("timedOut"))
        .filteredOn(row -> !row.toList().contains("SUCCESS"))
        .containsExactlyInAnyOrder(
            tuple("cycle", "SUCCESS_PERCENTAGE_FAILURE", null),
            tuple("brokenCause", "SUCCESS_PERCENTAGE_FAILURE", null),
            tuple("timeOutInACycle", "SUCCESS_PERCENTAGE_FAILURE", "true"),
            tuple("changingCause", "SUCCESS_PERCENTAGE_FAILURE", null),
            tuple("endlessCause", "SUCCESS_PERCENTAGE_FAILURE", null));
  }

  @Test
  public void anEmptyRunIsAValidReport() throws Exception {
    XmlSuite suite = new XmlSuite();
    suite.setName("empty");
    TestNG testng = Report.newTestNG();
    testng.setXmlSuites(List.of(suite));
    Report report = Report.of(testng);

    assertThat(report.nodes())
        .extracting(Node::kind, Node::name)
        .containsExactly(tuple("SUITE", "empty"));
    assertThat(report.standardCounts()).containsOnly(entry("none", 1L));
  }

  @Test
  public void theOfficialHtmlReportReadsTheFile() throws Exception {
    Report report = Report.of(RetrySample.class, ConfigurationFailureSample.class);
    Path html = report.eventsFile.resolveSibling("report.html");

    new DefaultHtmlReportWriter()
        .writeHtmlReport(List.of(report.eventsFile, report.hierarchyFile), html);

    assertThat(html).content().contains("neverPasses", "connect");
  }

  private static Report withParameters(Class<?> sample) throws Exception {
    TestNG testng = Report.newTestNG();
    testng.setTestClasses(new Class<?>[] {sample});
    return withParameters(testng);
  }

  private static Report withParameters(TestNG testng) throws Exception {
    System.setProperty(OpenTestReportListener.PARAMETERS_PROPERTY, "true");
    try {
      return Report.of(testng);
    } finally {
      System.clearProperty(OpenTestReportListener.PARAMETERS_PROPERTY);
    }
  }

  private static void assertOutcome(Node node, String status, int attempts, boolean recovered) {
    assertThat(node.outcome("status")).as("%s", node).isEqualTo(status);
    assertThat(node.outcome("history")).isEqualTo("COMPLETE");
    assertThat(node.outcome("attempts")).as("%s", node).isEqualTo(String.valueOf(attempts));
    assertThat(node.outcome("recovered")).isEqualTo(String.valueOf(recovered));
    assertThat(node.attempts()).hasSize(attempts);
  }

  private static Element throwableOf(Node node) {
    List<Element> results = Report.children(node.element, Report.CORE, "result");
    assertThat(results).as("results of %s", node).hasSize(1);
    List<Element> throwables = Report.children(results.get(0), Report.JAVA, "throwable");
    assertThat(throwables).as("exceptions of %s", node).hasSize(1);
    return throwables.get(0);
  }
}
