package org.testng.reporters;

import java.io.File;
import java.text.SimpleDateFormat;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import org.testng.IReporter;
import org.testng.ISuite;
import org.testng.ISuiteResult;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.Reporter;
import org.testng.internal.Utils;
import org.testng.internal.reporters.ParameterSnapshotReader;
import org.testng.internal.reporters.ReportPathResolver;
import org.testng.util.TimeUtils;

/**
 * The code that {@link XMLReporter} and {@link PerSuiteXMLReporter} share. {@link XMLReporter}
 * writes one report for the run, and {@link PerSuiteXMLReporter} writes one report for each suite.
 * For {@link XMLReporter}, the file fragmentation level of the configuration decides whether a
 * suite goes into the main report or into a file of its own. See {@link #writeSuite}. {@link
 * PerSuiteXMLReporter} uses the same code, but at {@link XMLReporterConfig#FF_LEVEL_SUITE} and
 * {@link XMLReporterConfig#FF_LEVEL_SUITE_RESULT} its main report replaces the file of the suite.
 * So the report holds no test results, only a {@code <suite>} element that points to the report
 * itself (GITHUB-3828).
 *
 * <p>This class implements {@link ParameterSnapshotReader}. So the run asks TestNG to store and
 * keep the parameter snapshots for both XML reporters, and for each subclass of this class. An XML
 * reporter cannot ask for the snapshots itself, because TestNG calls it only after all the
 * invocations of the run end. See {@link ParameterSnapshotReader}.
 */
public abstract class AbstractXmlReporter
    implements IReporter, ICustomizeXmlReport, ParameterSnapshotReader {

  private final XMLReporterConfig config = new XMLReporterConfig();

  /**
   * Returns the name of the report file. It is the value of the system property {@code
   * testng.report.xml.name}, or {@code testng-results.xml} when the property is not set.
   *
   * @return the name of the report file.
   */
  public String fileName() {
    return RuntimeBehavior.getDefaultFileNameForXmlReports();
  }

  @Override
  public XMLReporterConfig getConfig() {
    return config;
  }

  @Override
  public void addCustomTagsFor(XMLStringBuffer xmlBuffer, ITestResult testResult) {}

  /**
   * Writes the lines of {@link Reporter#getOutput()} as a {@code <reporter-output>} element.
   *
   * @param xmlBuffer the buffer to write to.
   */
  protected final void writeReporterOutput(XMLStringBuffer xmlBuffer) {
    writeReporterOutput(xmlBuffer, Reporter.getOutput());
  }

  /**
   * Writes lines of output as a {@code <reporter-output>} element, with one {@code <line>} element
   * for each line. It skips a {@code null} line.
   *
   * @param xmlBuffer the buffer to write to.
   * @param output the lines to write.
   */
  protected final void writeReporterOutput(XMLStringBuffer xmlBuffer, List<String> output) {
    // TODO: Cosmin - maybe each line should not get its own <line> element.
    xmlBuffer.push(XMLReporterConfig.TAG_REPORTER_OUTPUT);
    for (String line : output) {
      if (line != null) {
        xmlBuffer.push(XMLReporterConfig.TAG_LINE);
        xmlBuffer.addCDATA(line);
        xmlBuffer.pop();
      }
    }
    xmlBuffer.pop();
  }

  /**
   * Writes a suite. The file fragmentation level of the configuration decides where. At {@link
   * XMLReporterConfig#FF_LEVEL_NONE}, it writes the suite into {@code rootBuffer}. At {@link
   * XMLReporterConfig#FF_LEVEL_SUITE} and {@link XMLReporterConfig#FF_LEVEL_SUITE_RESULT}, it
   * writes a {@code <suite>} element with the URL of a file of its own into {@code rootBuffer}.
   * Then it writes the suite to that file, in the directory of the suite. At any other level, it
   * throws an {@link AssertionError} (GITHUB-3829).
   *
   * @param rootBuffer the buffer of the main report.
   * @param suite the suite to write.
   */
  protected final void writeSuite(XMLStringBuffer rootBuffer, ISuite suite) {
    writeSuite(rootBuffer, suite, /* perSuite= */ false);
  }

  final void writeSuite(XMLStringBuffer rootBuffer, ISuite suite, boolean perSuite) {
    switch (config.getFileFragmentationLevel()) {
      case XMLReporterConfig.FF_LEVEL_NONE:
        break;
      case XMLReporterConfig.FF_LEVEL_SUITE:
      case XMLReporterConfig.FF_LEVEL_SUITE_RESULT:
        // A per-suite report already occupies the file that the suite link would point to.
        if (!perSuite) {
          File suiteFile = referenceSuite(rootBuffer, suite);
          writeSuiteToFile(suiteFile, suite);
          return;
        }
        break;
      default:
        throw new AssertionError("Unexpected value: " + config.getFileFragmentationLevel());
    }
    writeSuiteToBuffer(rootBuffer, suite);
  }

  private void writeSuiteToFile(File suiteFile, ISuite suite) {
    XMLStringBuffer xmlBuffer = new XMLStringBuffer();
    writeSuiteToBuffer(xmlBuffer, suite);
    File parentDir = suiteFile.getParentFile();
    boolean ignored = suiteFile.getParentFile().mkdirs();
    if (parentDir.exists() || suiteFile.getParentFile().exists()) {
      Utils.writeUtf8File(
          parentDir.getAbsolutePath(), ReportPathResolver.component(fileName()), xmlBuffer.toXML());
    }
  }

  private File referenceSuite(XMLStringBuffer xmlBuffer, ISuite suite) {
    String relativePath =
        ReportPathResolver.component(suite.getName())
            + "/"
            + ReportPathResolver.component(fileName());
    File suiteFile =
        ReportPathResolver.directory(config.getOutputDirectory(), suite.getName())
            .resolve(ReportPathResolver.component(fileName()))
            .toFile();
    Properties attrs = new Properties();
    attrs.setProperty(XMLReporterConfig.ATTR_URL, relativePath);
    xmlBuffer.addEmptyElement(XMLReporterConfig.TAG_SUITE, attrs);
    return suiteFile;
  }

  private void writeSuiteToBuffer(XMLStringBuffer xmlBuffer, ISuite suite) {
    xmlBuffer.push(XMLReporterConfig.TAG_SUITE, getSuiteAttributes(suite));
    writeSuiteGroups(xmlBuffer, suite);

    Map<String, ISuiteResult> results = suite.getResults();
    XMLSuiteResultWriter suiteResultWriter = new XMLSuiteResultWriter(config, this);
    for (Map.Entry<String, ISuiteResult> result : results.entrySet()) {
      suiteResultWriter.writeSuiteResult(xmlBuffer, result.getValue());
    }

    xmlBuffer.pop();
  }

  private Set<ITestNGMethod> getUniqueMethodSet(Collection<ITestNGMethod> methods) {
    return new LinkedHashSet<>(methods);
  }

  private void writeSuiteGroups(XMLStringBuffer xmlBuffer, ISuite suite) {
    xmlBuffer.push(XMLReporterConfig.TAG_GROUPS);
    Map<String, Collection<ITestNGMethod>> methodsByGroups = suite.getMethodsByGroups();
    for (Map.Entry<String, Collection<ITestNGMethod>> entry : methodsByGroups.entrySet()) {
      Properties groupAttrs = new Properties();
      groupAttrs.setProperty(XMLReporterConfig.ATTR_NAME, entry.getKey());
      xmlBuffer.push(XMLReporterConfig.TAG_GROUP, groupAttrs);
      Set<ITestNGMethod> groupMethods = getUniqueMethodSet(entry.getValue());
      for (ITestNGMethod groupMethod : groupMethods) {
        Properties methodAttrs = new Properties();
        methodAttrs.setProperty(XMLReporterConfig.ATTR_NAME, groupMethod.getMethodName());
        methodAttrs.setProperty(XMLReporterConfig.ATTR_METHOD_SIG, groupMethod.toString());
        methodAttrs.setProperty(XMLReporterConfig.ATTR_CLASS, groupMethod.getRealClass().getName());
        xmlBuffer.addEmptyElement(XMLReporterConfig.TAG_METHOD, methodAttrs);
      }
      xmlBuffer.pop();
    }
    xmlBuffer.pop();
  }

  private Properties getSuiteAttributes(ISuite suite) {
    Properties props = new Properties();
    props.setProperty(XMLReporterConfig.ATTR_NAME, suite.getName());

    // Calculate the duration
    Map<String, ISuiteResult> results = suite.getResults();
    Instant minStart = null;
    Instant maxEnd = null;
    // TODO: Maybe this can avoid going through the results twice.
    for (Map.Entry<String, ISuiteResult> result : results.entrySet()) {
      ITestContext testContext = result.getValue().getTestContext();
      Instant start = testContext.getStartInstant();
      Instant end = testContext.getEndInstant();
      if (minStart == null || minStart.isAfter(start)) {
        minStart = start;
      }
      Instant candidate = end != null ? end : start;
      if (maxEnd == null || maxEnd.isBefore(candidate)) {
        maxEnd = candidate;
      }
    }
    // candidate is the start when a context has not finished, and getStartInstant() is never
    // null. So the loop sets both values in its first pass, or never. They are null together, and
    // only for a suite with no results.
    Instant start = minStart == null ? Instant.now() : minStart;
    setDurationAttributes(config, props, start, maxEnd == null ? start : maxEnd);
    return props;
  }

  /**
   * Sets the start, end and duration attributes from two dates.
   *
   * @param config the configuration that gives the timestamp format.
   * @param attributes the attributes to set.
   * @param minStartDate the start.
   * @param maxEndDate the end.
   * @deprecated Use {@link #setDurationAttributes(XMLReporterConfig, Properties, Instant, Instant)}
   *     instead.
   */
  @Deprecated
  protected static void setDurationAttributes(
      XMLReporterConfig config, Properties attributes, Date minStartDate, Date maxEndDate) {
    setDurationAttributes(config, attributes, minStartDate.toInstant(), maxEndDate.toInstant());
  }

  /**
   * Sets the {@code started-at}, {@code finished-at} and {@code duration-ms} attributes. It formats
   * the two times with the timestamp format of the configuration.
   *
   * @param config the configuration that gives the timestamp format.
   * @param attributes the attributes to set.
   * @param minStart the start.
   * @param maxEnd the end.
   */
  protected static void setDurationAttributes(
      XMLReporterConfig config, Properties attributes, Instant minStart, Instant maxEnd) {

    String startTime = formatTimestamp(minStart.toEpochMilli(), config.getTimestampFormat());
    String endTime = formatTimestamp(maxEnd.toEpochMilli(), config.getTimestampFormat());
    long duration = Duration.between(minStart, maxEnd).toMillis();

    attributes.setProperty(XMLReporterConfig.ATTR_STARTED_AT, startTime);
    attributes.setProperty(XMLReporterConfig.ATTR_FINISHED_AT, endTime);
    attributes.setProperty(XMLReporterConfig.ATTR_DURATION_MS, Long.toString(duration));
  }

  /**
   * Formats a time. The default XML pattern uses the English locale. Another pattern uses the
   * default locale of the JVM. Both use the time zone of {@code RuntimeBehavior.getTimeZone()}.
   */
  static String formatTimestamp(long millis, String pattern) {
    if (!XMLReporterConfig.FMT_DEFAULT.equals(pattern)) {
      return TimeUtils.formatTimeInLocalOrSpecifiedTimeZone(millis, pattern);
    }
    SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.ENGLISH);
    format.setTimeZone(org.testng.internal.RuntimeBehavior.getTimeZone());
    return format.format(millis);
  }

  /**
   * Returns the counts as the attributes of the {@code <testng-results>} element. It adds the
   * {@code retried} attribute only when that count is above 0.
   *
   * @param count the counts.
   * @return the attributes.
   */
  protected final Properties writeSummaryCount(Count count) {
    Properties p = new Properties();
    p.put("passed", count.passed);
    p.put("failed", count.failed);
    p.put("skipped", count.skipped);
    if (count.retried > 0) {
      p.put("retried", count.retried);
    }
    p.put("ignored", count.ignored);
    p.put("total", count.total());
    return p;
  }

  /**
   * Counts the passed, failed and skipped test results of a suite. It does not count the results
   * that failed within the success percentage (GITHUB-3830). A skipped result that TestNG retried
   * counts as retried, not as skipped. An ignored test is an excluded method that is a test.
   *
   * @param s the suite.
   * @return the counts.
   */
  protected final Count computeCountForSuite(ISuite s) {
    int passed = 0;
    int failed = 0;
    int skipped = 0;
    int retried = 0;
    int ignored = 0;
    for (ISuiteResult sr : s.getResults().values()) {
      ITestContext testContext = sr.getTestContext();
      passed += testContext.getPassedTests().size();
      failed +=
          testContext.getFailedTests().size()
              + testContext.getFailedButWithinSuccessPercentageTests().size();
      int retriedPerTest = 0;
      int skippedPerTest = 0;
      for (ITestResult result : testContext.getSkippedTests().getAllResults()) {
        if (result.wasRetried()) {
          retriedPerTest++;
        } else {
          skippedPerTest++;
        }
      }
      skipped += skippedPerTest;
      retried += retriedPerTest;
      ignored +=
          (int) testContext.getExcludedMethods().stream().filter(ITestNGMethod::isTest).count();
    }
    return Count.Builder.builder()
        .withPassed(passed)
        .withFailed(failed)
        .withSkipped(skipped)
        .withRetried(retried)
        .withIgnored(ignored)
        .build();
  }

  /** Counts of test results by status. See {@link AbstractXmlReporter#computeCountForSuite}. */
  public static class Count {
    private int passed;
    private int failed;
    private int skipped;
    private int retried;
    private int ignored;

    /**
     * Returns the sum of all the counts, retried and ignored included.
     *
     * @return the total.
     */
    public int total() {
      return passed + failed + skipped + retried + ignored;
    }

    /**
     * Adds the counts of another {@code Count} to this one.
     *
     * @param count the counts to add.
     */
    public void add(Count count) {
      this.passed += count.passed;
      this.failed += count.failed;
      this.skipped += count.skipped;
      this.retried += count.retried;
      this.ignored += count.ignored;
    }

    private Count(Builder builder) {
      passed = builder.passed;
      failed = builder.failed;
      skipped = builder.skipped;
      retried = builder.retried;
      ignored = builder.ignored;
    }

    /** Builds a {@link Count}. Each count that is not set is 0. */
    public static final class Builder {
      private int passed;
      private int failed;
      private int skipped;
      private int retried;
      private int ignored;

      private Builder() {}

      /**
       * Returns a new builder.
       *
       * @return the builder.
       */
      public static Builder builder() {
        return new Builder();
      }

      /**
       * Sets the number of passed tests.
       *
       * @param val the number.
       * @return this builder.
       */
      public Builder withPassed(int val) {
        passed = val;
        return this;
      }

      /**
       * Sets the number of failed tests.
       *
       * @param val the number.
       * @return this builder.
       */
      public Builder withFailed(int val) {
        failed = val;
        return this;
      }

      /**
       * Sets the number of skipped tests.
       *
       * @param val the number.
       * @return this builder.
       */
      public Builder withSkipped(int val) {
        skipped = val;
        return this;
      }

      /**
       * Sets the number of retried tests.
       *
       * @param val the number.
       * @return this builder.
       */
      public Builder withRetried(int val) {
        retried = val;
        return this;
      }

      /**
       * Sets the number of ignored tests.
       *
       * @param val the number.
       * @return this builder.
       */
      public Builder withIgnored(int val) {
        ignored = val;
        return this;
      }

      /**
       * Builds the {@link Count}.
       *
       * @return the new {@code Count}.
       */
      public Count build() {
        return new Count(this);
      }
    }
  }
}
