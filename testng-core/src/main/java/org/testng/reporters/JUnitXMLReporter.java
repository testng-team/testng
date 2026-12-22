package org.testng.reporters;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.testng.IExecutionListener;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.internal.AutoCloseableLock;
import org.testng.internal.IResultListener2;
import org.testng.internal.Utils;
import org.testng.internal.reporters.ReportPathResolver;
import org.testng.log4testng.Logger;

/**
 * A listener that writes a JUnit XML report for each {@code <test>}, when the test finishes. It
 * writes the report to the directory that {@link ITestContext#getOutputDirectory()} returns. By
 * default, that is the output directory of the suite. {@code generateFileName} decides the file
 * name.
 *
 * <p>The report of a test holds the results of that test. With the default listeners on and the
 * default test runner factory, TestNG adds a new instance of this listener to each {@code <test>}.
 * An instance that more than one {@code <test>} shares, for example through {@code
 * TestNG.addListener}, keeps the results of each test apart, also when the tests run in parallel. A
 * result that comes for a test after its report goes to the report of that test, which the instance
 * writes again. A late result of a {@code @BeforeSuite} or {@code @AfterSuite} method goes to the
 * next report while another test of the instance runs, and else to the report of its own test. A
 * result with no test context goes to the next report. Each result goes to exactly one report.
 *
 * <p>When the run ends, the instance lets go of the reports of the finished tests, so that an
 * instance that is used again for another run does not keep them.
 *
 * @author <a href='mailto:the[dot]mindstorm[at]gmail[dot]com'>Alex Popescu</a>
 */
public class JUnitXMLReporter implements IResultListener2, IExecutionListener {
  private static final Logger LOG = Logger.getLogger(JUnitXMLReporter.class);
  private static final Pattern ENTITY = Pattern.compile("&[a-zA-Z]+;.*");
  private static final Pattern LESS = Pattern.compile("<");
  private static final Pattern GREATER = Pattern.compile(">");
  private static final Pattern SINGLE_QUOTE = Pattern.compile("'");
  private static final Pattern QUOTE = Pattern.compile("\"");
  private static final Map<String, Pattern> ATTR_ESCAPES = new HashMap<>();

  static {
    ATTR_ESCAPES.put("&lt;", LESS);
    ATTR_ESCAPES.put("&gt;", GREATER);
    ATTR_ESCAPES.put("&apos;", SINGLE_QUOTE);
    ATTR_ESCAPES.put("&quot;", QUOTE);
  }

  /** The results that go to one report. Guarded by {@code m_resultsLock}. */
  private static final class TestResults {
    private final List<ITestResult> allTests = new ArrayList<>();
    private final List<ITestResult> configIssues = new ArrayList<>();
    private int numFailed;

    private void add(ITestResult tr, boolean configuration, boolean failure) {
      (configuration ? configIssues : allTests).add(tr);
      if (failure) {
        numFailed++;
      }
    }
  }

  /**
   * The report of a finished test: the results of the test, those that it took for the next report,
   * and its file name once it is written. A late result of the test goes into it, and the report is
   * written again. Writes hold the lock of this object, and each takes its copy of the results
   * inside that lock, so a later write never holds fewer results than an earlier one.
   */
  private static final class Report {
    private final TestResults own;
    private final TestResults unbound;
    private @Nullable String fileName;

    private Report(TestResults own, TestResults unbound) {
      this.own = own;
      this.unbound = unbound;
    }
  }

  /** A copy of the results of one report, taken under {@code m_resultsLock}. */
  private static final class Snapshot {
    private final List<ITestResult> allTests = new ArrayList<>();
    private final List<ITestResult> configIssues = new ArrayList<>();
    private int numFailed;

    private Snapshot(TestResults own, TestResults unbound) {
      configIssues.addAll(unbound.configIssues);
      configIssues.addAll(own.configIssues);
      allTests.addAll(unbound.allTests);
      allTests.addAll(own.allTests);
      numFailed = own.numFailed + unbound.numFailed;
    }
  }

  // Guards the results of each test, the reports of the finished tests, the running tests and the
  // next-report bucket together. A result is stored under it, and onFinish takes the results of
  // its report under it in one step: it removes the bucket of the test, swaps out the next bucket
  // and keeps both as the report of the test. So a result is stored either before that take, into
  // the report, or after it, by the rule for a late result. The file is written outside it.
  private final Object m_resultsLock = new Object();
  // One instance can see several <test> elements at once: a listener from -listener or
  // TestNG.addListener is shared by every test of the run, and under parallel="tests" they run
  // side by side. So the results are kept per test, and onFinish of one test writes only its own.
  private final Map<ITestContext, TestResults> m_results = new HashMap<>();
  // The tests that started and did not finish yet.
  private final Set<ITestContext> m_started = new HashSet<>();
  // The reports of the finished tests, for the results that come after the report of their test.
  // A report holds its results, and each result holds its context, so a weak map would never let
  // an entry go. onExecutionFinish removes them instead.
  private final Map<ITestContext, Report> m_reports = new HashMap<>();
  // The results for the next report: those with no test context, and the late results of a
  // @BeforeSuite or @AfterSuite method while another test of this instance still runs.
  private TestResults m_unbound = new TestResults();
  // The file names that this instance gave, for each output directory.
  private final Map<String, Set<String>> m_fileNames = new HashMap<>();
  private int m_fileNameIncrementer = 0;

  /** Stores the result. */
  @Override
  public void onTestSuccess(ITestResult tr) {
    store(tr, false, false);
  }

  @Override
  public void onTestFailedButWithinSuccessPercentage(ITestResult tr) {
    store(tr, false, false);
  }

  /** Stores the result, and counts it as a failure. */
  @Override
  public void onTestFailure(ITestResult tr) {
    store(tr, false, true);
  }

  /** Stores the result. */
  @Override
  public void onTestSkipped(ITestResult tr) {
    store(tr, false, false);
  }

  /**
   * Stores a result for the report of its test. A result that comes after the report of its test
   * was taken is a late result:
   *
   * <ul>
   *   <li>The result of a test method, or of a configuration method that is not a suite method,
   *       goes to the report of its own test, which this method writes again. It never goes to the
   *       report of another test.
   *   <li>The result of a {@code @BeforeSuite} or {@code @AfterSuite} method belongs to the whole
   *       suite. While another test of this instance runs, it goes to the next report, as a result
   *       with no test context does. When no test of this instance runs, no report may follow, so
   *       it goes to the report of the test that TestNG gave it, which this method writes again.
   * </ul>
   */
  private void store(ITestResult tr, boolean configuration, boolean failure) {
    ITestContext context = tr.getTestContext();
    if (context == null) {
      synchronized (m_resultsLock) {
        m_unbound.add(tr, configuration, failure);
      }
      return;
    }
    boolean rewrite = false;
    synchronized (m_resultsLock) {
      Report report = m_reports.get(context);
      if (report == null) {
        m_results
            .computeIfAbsent(context, ignored -> new TestResults())
            .add(tr, configuration, failure);
      } else if (isSuiteMethod(tr) && isAnyTestRunning()) {
        m_unbound.add(tr, configuration, failure);
      } else {
        report.own.add(tr, configuration, failure);
        rewrite = true;
      }
    }
    if (rewrite) {
      generateReport(context);
    }
  }

  private static boolean isSuiteMethod(ITestResult tr) {
    ITestNGMethod method = tr.getMethod();
    return method != null
        && (method.isBeforeSuiteConfiguration() || method.isAfterSuiteConfiguration());
  }

  // The caller holds the lock of the results. A test runs from onStart, or from its first result
  // when no onStart came, until onFinish.
  private boolean isAnyTestRunning() {
    return !m_started.isEmpty() || !m_results.isEmpty();
  }

  /** Marks the test as running. */
  @Override
  public void onStart(ITestContext context) {
    synchronized (m_resultsLock) {
      if (!m_reports.containsKey(context)) {
        m_started.add(context);
      }
    }
  }

  /**
   * Takes the results of the test and those that go to the next report, and writes the report from
   * them. A result that comes for the test after that is a late result, see {@code store}.
   */
  @Override
  public void onFinish(ITestContext context) {
    synchronized (m_resultsLock) {
      m_started.remove(context);
      TestResults own = m_results.remove(context);
      m_reports.put(context, new Report(own == null ? new TestResults() : own, m_unbound));
      m_unbound = new TestResults();
    }
    generateReport(context);
  }

  /**
   * Lets go of the reports of the finished tests. TestNG calls this when the run ends, after the
   * {@code @AfterSuite} methods of every suite, so no late result can come for those tests any
   * more. TestNG keeps one execution listener of each class, and an instance from {@code -listener}
   * or {@code TestNG.addListener} is registered before the instances that it adds to each {@code
   * <test>}, so the shared instance is the one that gets this call.
   */
  @Override
  public void onExecutionFinish() {
    synchronized (m_resultsLock) {
      m_reports.clear();
    }
  }

  /** The number of finished tests whose reports this instance still keeps, for the tests. */
  int keptReportCount() {
    synchronized (m_resultsLock) {
      return m_reports.size();
    }
  }

  /** @see org.testng.IConfigurationListener#onConfigurationFailure(org.testng.ITestResult) */
  @Override
  public void onConfigurationFailure(ITestResult itr) {
    store(itr, true, false);
  }

  /** @see org.testng.IConfigurationListener#onConfigurationSkip(org.testng.ITestResult) */
  @Override
  public void onConfigurationSkip(ITestResult itr) {
    store(itr, true, false);
  }

  /** @see org.testng.IConfigurationListener#onConfigurationSuccess(org.testng.ITestResult) */
  @Override
  public void onConfigurationSuccess(ITestResult itr) {}

  /**
   * Writes the report of a test from the stored results. The report lists the failed and skipped
   * configuration methods, then the tests, and then the excluded methods as ignored. When TestNG
   * cannot write the file, this method does not throw an exception. For a finished test, it writes
   * the results that onFinish took and the late results of the test, to the file of its first
   * write. For a test that did not finish, it writes the results stored so far for the test and for
   * the next report, and keeps them.
   *
   * @param context the context of the test.
   */
  protected void generateReport(ITestContext context) {
    Report report;
    Snapshot live = null;
    synchronized (m_resultsLock) {
      report = m_reports.get(context);
      if (report == null) {
        live = new Snapshot(m_results.getOrDefault(context, new TestResults()), m_unbound);
      }
    }
    if (report == null) {
      writeReport(context, Objects.requireNonNull(live), null);
      return;
    }
    synchronized (report) {
      Snapshot results;
      synchronized (m_resultsLock) {
        results = new Snapshot(report.own, report.unbound);
      }
      writeReport(context, results, report);
    }
  }

  private void writeReport(ITestContext context, Snapshot results, @Nullable Report report) {
    XMLStringBuffer document = new XMLStringBuffer();
    document.addComment("Generated by " + getClass().getName());

    Properties attrs = new Properties();
    attrs.setProperty(XMLConstants.ATTR_ERRORS, "0");
    attrs.setProperty(XMLConstants.ATTR_FAILURES, Integer.toString(results.numFailed));
    attrs.setProperty(
        XMLConstants.ATTR_IGNORED, Integer.toString(context.getExcludedMethods().size()));
    try {
      attrs.setProperty(XMLConstants.ATTR_HOSTNAME, InetAddress.getLocalHost().getHostName());
    } catch (UnknownHostException e) {
      // ignore
    }
    Set<String> packages = getPackages(context);
    if (!packages.isEmpty()) {
      attrs.setProperty(XMLConstants.ATTR_NAME, context.getCurrentXmlTest().getName());
      //        attrs.setProperty(XMLConstants.ATTR_PACKAGE, packages.iterator().next());
    }

    attrs.setProperty(XMLConstants.ATTR_TESTS, Integer.toString(results.allTests.size()));
    attrs.setProperty(XMLConstants.ATTR_TIME, Double.toString(Utils.durationOf(context) / 1000.0));

    attrs.setProperty(XMLConstants.ATTR_TIMESTAMP, formattedTime());

    document.push(XMLConstants.TESTSUITE, attrs);

    createElementFromTestResults(document, results.configIssues);
    createElementFromTestResults(document, results.allTests);
    createElementFromIgnoredTests(document, context);

    document.pop();
    try {
      ReportPathResolver.validateDirectory(context.getOutputDirectory());
      Utils.writeUtf8File(
          context.getOutputDirectory(), fileNameOf(context, report) + ".xml", document.toXML());
    } catch (RuntimeException | Error reportFailed) {
      // This class is a listener, not an IReporter. TestNG catches the exceptions of each
      // IReporter, but TestRunner does not catch an exception from onFinish. So an exception here
      // ends the whole run, and TestNG writes no other report. So this listener catches its own
      // exceptions. It loses its file and logs the error.
      //
      // Catch Error too. toXML() holds the whole report in memory twice, and an OutOfMemoryError
      // is not a RuntimeException.
      LOG.error("JUnit XML report for " + context.getName() + " failed", reportFailed);
    }
  }

  /**
   * Returns the file name of a report. A finished test keeps the name of its first write, so that
   * writing it again for a late result replaces that file and does not take a new name.
   */
  private @Nullable String fileNameOf(ITestContext context, @Nullable Report report) {
    if (report == null) {
      return generateFileName(context);
    }
    if (report.fileName == null) {
      report.fileName = generateFileName(context);
    }
    return report.fileName;
  }

  static String formattedTime() {
    return AbstractXmlReporter.formatTimestamp(
        System.currentTimeMillis(), XMLReporterConfig.FMT_DEFAULT);
  }

  private final AutoCloseableLock lock = new AutoCloseableLock();

  private void createElementFromTestResults(
      XMLStringBuffer document, Collection<ITestResult> results) {
    try (AutoCloseableLock ignore = lock.lock()) {
      for (ITestResult tr : results) {
        createElement(document, tr);
      }
    }
  }

  private void createElementFromIgnoredTests(XMLStringBuffer doc, ITestContext context) {
    try (AutoCloseableLock ignore = lock.lock()) {
      Collection<ITestNGMethod> methods = context.getExcludedMethods();
      for (ITestNGMethod method : methods) {
        Properties properties = getPropertiesFor(method, 0);
        doc.push(XMLConstants.TESTCASE, properties);
        doc.addEmptyElement(XMLConstants.ATTR_IGNORED);
        doc.pop();
      }
    }
  }

  private Properties getPropertiesFor(ITestNGMethod method, long elapsedTimeMillis) {
    Properties attrs = new Properties();
    String name = Utils.detailedMethodName(method, false);
    attrs.setProperty(XMLConstants.ATTR_NAME, name);
    attrs.setProperty(XMLConstants.ATTR_CLASSNAME, method.getRealClass().getName());
    attrs.setProperty(XMLConstants.ATTR_TIME, Double.toString(((double) elapsedTimeMillis) / 1000));
    return attrs;
  }

  private Set<String> getPackages(ITestContext context) {
    Set<String> result = new HashSet<>();
    for (ITestNGMethod m : context.getAllTestMethods()) {
      Package pkg = m.getRealClass().getPackage();
      if (pkg != null) {
        result.add(pkg.getName());
      }
    }
    return result;
  }

  private void createElement(XMLStringBuffer doc, ITestResult tr) {

    long elapsedTimeMillis = tr.getEndMillis() - tr.getStartMillis();
    ITestNGMethod method = tr.getMethod();
    Properties attrs = getPropertiesFor(method, elapsedTimeMillis);
    if (method.isTest()) {
      attrs.setProperty(XMLConstants.ATTR_NAME, tr.getName());
    }

    if ((ITestResult.FAILURE == tr.getStatus()) || (ITestResult.SKIP == tr.getStatus())) {
      doc.push(XMLConstants.TESTCASE, attrs);

      if (ITestResult.FAILURE == tr.getStatus()) {
        createFailureElement(doc, tr);
      } else if (ITestResult.SKIP == tr.getStatus()) {
        createSkipElement(doc);
      }

      doc.pop();
    } else {
      doc.addEmptyElement(XMLConstants.TESTCASE, attrs);
    }
  }

  private void createFailureElement(XMLStringBuffer doc, ITestResult tr) {
    Properties attrs = new Properties();
    Throwable t = tr.getThrowable();
    if (t != null) {
      attrs.setProperty(XMLConstants.ATTR_TYPE, t.getClass().getName());
      String message = t.getMessage();
      if ((message != null) && !message.isEmpty()) {
        attrs.setProperty(XMLConstants.ATTR_MESSAGE, encodeAttr(message)); // Escape it.
      }
      doc.push(XMLConstants.FAILURE, attrs);
      doc.addCDATA(Utils.shortStackTrace(t, false));
      doc.pop();
    } else {
      doc.addEmptyElement(XMLConstants.FAILURE); // A failure with no exception.
    }
  }

  private void createSkipElement(XMLStringBuffer doc) {
    doc.addEmptyElement(XMLConstants.SKIPPED);
  }

  private String encodeAttr(String attr) {
    String result = replaceAmpersand(attr);
    for (Map.Entry<String, Pattern> e : ATTR_ESCAPES.entrySet()) {
      result = e.getValue().matcher(result).replaceAll(e.getKey());
    }

    return result;
  }

  private String replaceAmpersand(String str) {
    int start = 0;
    int idx = str.indexOf('&', start);
    if (idx == -1) {
      return str;
    }
    StringBuilder result = new StringBuilder();
    while (idx != -1) {
      result.append(str, start, idx);
      if (JUnitXMLReporter.ENTITY.matcher(str.substring(idx)).matches()) {
        // It is an entity. Keep the ampersand.
        result.append("&");
      } else {
        result.append("&amp;");
      }
      start = idx + 1;
      idx = str.indexOf('&', start);
    }
    result.append(str.substring(start));

    return result.toString();
  }

  /**
   * Returns the file name of the report of a test, without the extension. The file name is the test
   * name. If this instance already gave that name in the output directory of the test, a number
   * from {@code m_fileNameIncrementer} follows the test name. The number goes up until this
   * instance did not give the name in the directory yet. So each report of this instance gets a
   * file of its own. See GITHUB-3841. A new instance of this listener starts the names again, so
   * its reports can replace those of an earlier run.
   *
   * <p>The directory counts by its canonical path, so two spellings of one directory, such as
   * {@code out} and {@code out/.}, share the names. The method is synchronized because tests that
   * share this instance can finish in parallel.
   *
   * @param context the context of the test.
   * @return the file name, after {@link ReportPathResolver#component} makes it safe.
   */
  private synchronized @Nullable String generateFileName(ITestContext context) {
    Set<String> given =
        m_fileNames.computeIfAbsent(
            canonicalPath(context.getOutputDirectory()), directory -> new HashSet<>());
    String fileName = ReportPathResolver.component(context.getName());
    while (!given.add(fileName)) {
      fileName = ReportPathResolver.component(context.getName() + m_fileNameIncrementer++);
    }
    return fileName;
  }

  private static String canonicalPath(String directory) {
    File file = new File(directory);
    try {
      return file.getCanonicalPath();
    } catch (IOException e) {
      // The absolute path still tells most directories apart.
      return file.getAbsolutePath();
    }
  }
}
