package org.testng.reporters;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Properties;
import java.util.Queue;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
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
 * result with no test context, or one that comes for a test after its report, such as a failed
 * {@code @AfterSuite} method, goes to the next report that the instance writes. Each result goes to
 * exactly one report.
 *
 * @author <a href='mailto:the[dot]mindstorm[at]gmail[dot]com'>Alex Popescu</a>
 */
public class JUnitXMLReporter implements IResultListener2 {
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

  /** The results that go to one report. */
  private static final class TestResults {
    private final Queue<ITestResult> allTests = new ConcurrentLinkedDeque<>();
    private final Queue<ITestResult> configIssues = new ConcurrentLinkedDeque<>();
    private final AtomicInteger numFailed = new AtomicInteger();
  }

  /** The results that one call of onFinish took for its report, and that no other report gets. */
  private static final class Claimed {
    private final TestResults own;
    private final TestResults unbound;

    private Claimed(TestResults own, TestResults unbound) {
      this.own = own;
      this.unbound = unbound;
    }
  }

  // Guards m_results, m_finished and m_unbound together. A result is stored under it, and onFinish
  // takes the results of its report under it, so a result is stored either before a report takes it
  // or after, into a bucket that only a later report takes. The report is written outside it.
  private final Object m_resultsLock = new Object();
  // One instance can see several <test> elements at once: a listener from -listener or
  // TestNG.addListener is shared by every test of the run, and under parallel="tests" they run
  // side by side. So the results are kept per test, and onFinish of one test writes only its own.
  private final Map<ITestContext, TestResults> m_results = new HashMap<>();
  // The tests whose report onFinish took. A result that comes for one of them later must not open
  // an entry that no onFinish would remove. Weak, so that the contexts of a long run can go.
  private final Set<ITestContext> m_finished = Collections.newSetFromMap(new WeakHashMap<>());
  // A result with no test context, or with the context of a finished test, goes to the next report.
  private TestResults m_unbound = new TestResults();
  // The results that onFinish took, for generateReport while onFinish runs.
  private final Map<ITestContext, Claimed> m_claimed = new ConcurrentHashMap<>();
  private final Map<String, String> m_fileNameMap = new HashMap<>();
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

  private void store(ITestResult tr, boolean configuration, boolean failure) {
    ITestContext context = tr.getTestContext();
    synchronized (m_resultsLock) {
      TestResults results;
      if (context == null || m_finished.contains(context)) {
        results = m_unbound;
      } else {
        results = m_results.computeIfAbsent(context, ignored -> new TestResults());
      }
      (configuration ? results.configIssues : results.allTests).add(tr);
      if (failure) {
        results.numFailed.incrementAndGet();
      }
    }
  }

  /** Does nothing. */
  @Override
  public void onStart(ITestContext context) {}

  /**
   * Takes the results of the test and those that go to the next report, and writes the report from
   * them. A result that comes for the test after that goes to the next report.
   */
  @Override
  public void onFinish(ITestContext context) {
    Claimed claimed;
    synchronized (m_resultsLock) {
      m_finished.add(context);
      TestResults own = m_results.remove(context);
      claimed = new Claimed(own == null ? new TestResults() : own, m_unbound);
      m_unbound = new TestResults();
    }
    m_claimed.put(context, claimed);
    try {
      generateReport(context);
    } finally {
      m_claimed.remove(context);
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
   * cannot write the file, this method does not throw an exception. Called from onFinish, it writes
   * the results that onFinish took. Called on its own, it writes the results stored so far for the
   * test and for the next report, and keeps them.
   *
   * @param context the context of the test.
   */
  protected void generateReport(ITestContext context) {
    Claimed claimed = m_claimed.get(context);
    if (claimed == null) {
      synchronized (m_resultsLock) {
        claimed = new Claimed(m_results.getOrDefault(context, new TestResults()), m_unbound);
      }
    }
    TestResults results = claimed.own;
    TestResults unbound = claimed.unbound;
    int numFailed = results.numFailed.get() + unbound.numFailed.get();

    XMLStringBuffer document = new XMLStringBuffer();
    document.addComment("Generated by " + getClass().getName());

    Properties attrs = new Properties();
    attrs.setProperty(XMLConstants.ATTR_ERRORS, "0");
    attrs.setProperty(XMLConstants.ATTR_FAILURES, Integer.toString(numFailed));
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

    attrs.setProperty(
        XMLConstants.ATTR_TESTS,
        Integer.toString(results.allTests.size() + unbound.allTests.size()));
    attrs.setProperty(XMLConstants.ATTR_TIME, Double.toString(Utils.durationOf(context) / 1000.0));

    attrs.setProperty(XMLConstants.ATTR_TIMESTAMP, formattedTime());

    document.push(XMLConstants.TESTSUITE, attrs);

    createElementFromTestResults(document, unbound.configIssues);
    createElementFromTestResults(document, results.configIssues);
    createElementFromTestResults(document, unbound.allTests);
    createElementFromTestResults(document, results.allTests);
    createElementFromIgnoredTests(document, context);

    document.pop();
    try {
      ReportPathResolver.validateDirectory(context.getOutputDirectory());
      Utils.writeUtf8File(
          context.getOutputDirectory(), generateFileName(context) + ".xml", document.toXML());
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
   * Returns the file name of the report of a test, without the extension. The key is the suite name
   * joined to the test name, with nothing between them. So two different pairs of names can give
   * the same key. The first time for a key, the file name is the test name. After that, a number
   * from {@code m_fileNameIncrementer} follows the test name.
   *
   * <p>The names are not always unique (GITHUB-3841). When two reports get the same name, the later
   * report replaces the earlier one. For example, the second report of a test named {@code T} can
   * get the name {@code T0}, which is also the name of the report of a test named {@code T0}. A new
   * instance of this listener starts the names again, so its reports can replace those of an
   * earlier run. It is synchronized because the reports of tests that finish in parallel are
   * written at the same time.
   *
   * @param context the context of the test.
   * @return the file name, after {@link ReportPathResolver#component} makes it safe.
   */
  private synchronized @Nullable String generateFileName(ITestContext context) {
    String fileName;
    String keyToSearch = context.getSuite().getName() + context.getName();
    if (m_fileNameMap.get(keyToSearch) == null) {
      fileName = context.getName();
    } else {
      fileName = context.getName() + m_fileNameIncrementer++;
    }

    m_fileNameMap.put(keyToSearch, fileName);
    return ReportPathResolver.component(fileName);
  }
}
