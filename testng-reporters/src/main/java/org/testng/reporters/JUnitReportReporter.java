package org.testng.reporters;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;
import org.testng.IReporter;
import org.testng.ISuite;
import org.testng.ISuiteResult;
import org.testng.ITestClass;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.Reporter;
import org.testng.collections.ListMultiMap;
import org.testng.collections.Maps;
import org.testng.collections.SetMultiMap;
import org.testng.internal.Utils;
import org.testng.internal.reporters.ReportPathResolver;
import org.testng.xml.XmlSuite;

/**
 * Writes a JUnit XML report for each test class that has a passed, failed or skipped test, a failed
 * configuration method, or a test method that the run leaves out. It leaves out the results that
 * failed within the success percentage (GITHUB-3824). It writes the reports to the {@code
 * junitreports} directory of the output directory. The file name is {@code TEST-}, then the class
 * name, then {@code .xml}. The report of a class holds those results from all the suites of the
 * run.
 *
 * <p>A failed configuration method shows as a test case. A test method that the run leaves out
 * shows as a skipped test case in the report of the test class that has it, such as a disabled test
 * method, a test method of an excluded group, or one that the {@code <include>} or {@code
 * <exclude>} tags leave out (GITHUB-1830). The time of a test can include the time of the before
 * and after method configuration methods of its instance. See {@code getNextConfiguration}.
 */
public class JUnitReportReporter implements IReporter {

  // The kinds of methods, in the order in which TestNG runs them for a class.
  private static final List<Predicate<ITestNGMethod>> RUN_ORDER =
      List.of(
          ITestNGMethod::isBeforeSuiteConfiguration,
          ITestNGMethod::isBeforeTestConfiguration,
          ITestNGMethod::isBeforeClassConfiguration,
          ITestNGMethod::isBeforeGroupsConfiguration,
          ITestNGMethod::isBeforeMethodConfiguration,
          ITestNGMethod::isTest,
          ITestNGMethod::isAfterMethodConfiguration,
          ITestNGMethod::isAfterGroupsConfiguration,
          ITestNGMethod::isAfterClassConfiguration,
          ITestNGMethod::isAfterTestConfiguration,
          ITestNGMethod::isAfterSuiteConfiguration);

  // Order the results by priority first. See GITHUB-1262. Then order the results with the same
  // priority by start time, as testng-results.xml does. The results come from hash sets. Without
  // the start time, their order is random. See GITHUB-421. A start time has only millisecond
  // resolution, and quick tests often share one, as do a failed @BeforeClass method and the tests
  // that it skips. Results that start in the same millisecond follow RUN_ORDER. Test methods then
  // follow the order of ISuite.getResults(), then of ITestContext.getAllTestMethods(). So the
  // results of one class in two <test> tags do not mix. Configuration methods of one kind follow
  // their names, as TestNG runs those of one class by default. Then the results of one method
  // follow the order of their data provider rows. A method interceptor can run the methods in
  // another order, and TestRunner keeps that order to itself. A configuration result does not
  // record the test method that it ran for. So the failed before and after method configurations
  // of several test methods come before and after all of those test methods, and the failures of
  // one configuration method keep the order of the hash sets.
  private static Comparator<ITestResult> reportOrder(Map<ITestNGMethod, Integer> methodOrder) {
    return Comparator.<ITestResult>comparingInt(result -> result.getMethod().getPriority())
        .thenComparingLong(ITestResult::getStartMillis)
        .thenComparingInt(result -> kind(result.getMethod()))
        .thenComparingInt(result -> methodOrder.getOrDefault(result.getMethod(), Integer.MAX_VALUE))
        .thenComparing(result -> result.getMethod().getMethodName())
        .thenComparingInt(ITestResult::getParameterIndex);
  }

  private static int kind(ITestNGMethod method) {
    for (int i = 0; i < RUN_ORDER.size(); i++) {
      if (RUN_ORDER.get(i).test(method)) {
        return i;
      }
    }
    return RUN_ORDER.size();
  }

  @Override
  public void generateReport(
      List<XmlSuite> xmlSuites, List<ISuite> suites, String defaultOutputDirectory) {

    Map<Class<?>, Set<ITestResult>> results = new HashMap<>();
    ListMultiMap<Object, ITestResult> befores = Maps.newListMultiMap();
    ListMultiMap<Object, ITestResult> afters = Maps.newListMultiMap();
    SetMultiMap<Class<?>, ITestNGMethod> mapping = new SetMultiMap<>(false);
    Map<ITestNGMethod, Integer> methodOrder = new HashMap<>();
    for (ISuite suite : suites) {
      Map<String, ISuiteResult> suiteResults = suite.getResults();
      addMapping(mapping, suite.getExcludedMethods());
      for (ISuiteResult sr : suiteResults.values()) {
        ITestContext tc = sr.getTestContext();
        for (ITestNGMethod method : tc.getAllTestMethods()) {
          methodOrder.putIfAbsent(method, methodOrder.size());
        }
        addResults(tc.getPassedTests().getAllResults(), results);
        addResults(tc.getFailedTests().getAllResults(), results);
        addResults(tc.getSkippedTests().getAllResults(), results);
        addResults(tc.getFailedConfigurations().getAllResults(), results);
        for (ITestResult tr : tc.getPassedConfigurations().getAllResults()) {
          ITestNGMethod configMethod = tr.getMethod();
          if (configMethod.isBeforeMethodConfiguration()) {
            befores.put(tr.getInstance(), tr);
          }
          if (configMethod.isAfterMethodConfiguration()) {
            afters.put(tr.getInstance(), tr);
          }
        }
      }
    }

    final String hostname = getHostName();
    Comparator<ITestResult> order = reportOrder(methodOrder);

    // A test class whose test methods were all left out has no result, but it has a report.
    Set<Class<?>> classes = new HashSet<>(results.keySet());
    classes.addAll(mapping.keySet());
    for (Class<?> cls : classes) {
      Properties p1 = new Properties();
      p1.setProperty(XMLConstants.ATTR_NAME, cls.getName());
      p1.setProperty(XMLConstants.ATTR_TIMESTAMP, JUnitXMLReporter.formattedTime());

      List<TestTag> testCases = new ArrayList<>();
      int failures = 0;
      int errors = 0;
      int skipped = 0;
      int testCount = 0;
      float totalTime = 0;

      Collection<ITestResult> iTestResults = sort(results.getOrDefault(cls, Set.of()), order);

      for (ITestResult tr : iTestResults) {

        long time = tr.getEndMillis() - tr.getStartMillis();

        time += getNextConfiguration(befores, tr);
        time += getNextConfiguration(afters, tr);

        Throwable t = tr.getThrowable();
        switch (tr.getStatus()) {
          case ITestResult.SKIP:
          case ITestResult.SUCCESS_PERCENTAGE_FAILURE:
            skipped++;
            break;

          case ITestResult.FAILURE:
            if (t instanceof AssertionError) {
              failures++;
            } else {
              errors++;
            }
            break;
        }

        totalTime += time;
        testCount++;
        TestTag testTag = createTestTagFor(tr, cls);
        testTag.properties.setProperty(XMLConstants.ATTR_TIME, "" + formatTime(time));
        testCases.add(testTag);
      }
      int ignored = mapping.get(cls).size();

      for (ITestNGMethod eachMethod : mapping.get(cls)) {
        testCases.add(createIgnoredTestTagFor(eachMethod, cls));
      }

      p1.setProperty(XMLConstants.ATTR_FAILURES, Integer.toString(failures));
      p1.setProperty(XMLConstants.ATTR_ERRORS, Integer.toString(errors));
      p1.setProperty(XMLConstants.SKIPPED, Integer.toString(skipped + ignored));
      p1.setProperty(XMLConstants.ATTR_NAME, cls.getName());
      p1.setProperty(XMLConstants.ATTR_TESTS, Integer.toString(testCount + ignored));
      p1.setProperty(XMLConstants.ATTR_TIME, "" + formatTime(totalTime));
      if (hostname != null) {
        p1.setProperty(XMLConstants.ATTR_HOSTNAME, hostname);
      }

      // Write the file.
      XMLStringBuffer xsb = new XMLStringBuffer();
      xsb.addComment("Generated by " + getClass().getName());

      xsb.push(XMLConstants.TESTSUITE, p1);
      for (TestTag testTag : testCases) {
        boolean testCaseHasChildElements = testTag.childTag != null || testTag.sysOut != null;
        if (putElement(xsb, XMLConstants.TESTCASE, testTag.properties, testCaseHasChildElements)) {

          if (testTag.childTag != null) {
            Properties p = new Properties();
            safeSetProperty(p, XMLConstants.ATTR_MESSAGE, testTag.message);
            safeSetProperty(p, XMLConstants.ATTR_TYPE, testTag.type);

            if (putElement(xsb, testTag.childTag, p, testTag.stackTrace != null)) {
              xsb.addCDATA(testTag.stackTrace);
              xsb.pop(testTag.childTag);
            }
          }

          // Add the Reporter output of the test case as a system-out element in the testcase.
          if (testTag.sysOut != null) {
            putElement(xsb, XMLConstants.SYSTEM_OUT, new Properties(), true);
            xsb.addCDATA(testTag.sysOut);
            xsb.pop(XMLConstants.SYSTEM_OUT);
          }
          xsb.pop(XMLConstants.TESTCASE);
        }
      }

      // Add all the lines of Reporter.getOutput() once, as a system-out element in the testsuite.
      List<String> output = Reporter.getOutput();
      if (!output.isEmpty()) {
        putElement(xsb, XMLConstants.SYSTEM_OUT, new Properties(), true);
        xsb.addCDATA(String.join("\n", output));
        xsb.pop(XMLConstants.SYSTEM_OUT);
      }

      xsb.pop(XMLConstants.TESTSUITE);

      String outputDirectory =
          ReportPathResolver.directory(defaultOutputDirectory, "junitreports").toString();
      // The name of a class, or the name that a subclass returns, can hold characters that are not
      // allowed in a file name.
      String fileName = Utils.replaceSpecialCharacters(getFileName(cls));
      if (!ReportPathResolver.isFileName(fileName)) {
        fileName = ReportPathResolver.component(fileName) + ".xml";
      }
      Utils.writeUtf8File(outputDirectory, fileName, xsb.toXML());
    }
  }

  private static Collection<ITestResult> sort(
      Set<ITestResult> results, Comparator<ITestResult> order) {
    List<ITestResult> sortedResults = new ArrayList<>(results);
    sortedResults.sort(order);
    return Collections.unmodifiableList(sortedResults);
  }

  private static @Nullable String getHostName() {
    try {
      return InetAddress.getLocalHost().getHostName();
    } catch (UnknownHostException e) {
      // ignore
      return null;
    }
  }

  private TestTag createIgnoredTestTagFor(ITestNGMethod method, Class<?> cls) {
    TestTag testTag = new TestTag(cls.getName(), method.getMethodName());
    testTag.childTag = XMLConstants.SKIPPED;
    return testTag;
  }

  private TestTag createTestTagFor(ITestResult tr, Class<?> cls) {
    TestTag testTag = new TestTag(cls.getName(), getTestName(tr));
    int status = tr.getStatus();
    if (status == ITestResult.SKIP || status == ITestResult.SUCCESS_PERCENTAGE_FAILURE) {
      testTag.childTag = XMLConstants.SKIPPED;
    } else if (status == ITestResult.FAILURE) {
      handleFailure(testTag, tr.getThrowable());
    }
    List<String> output = Reporter.getOutput(tr);
    if (!output.isEmpty()) {
      testTag.sysOut = String.join("\n", output);
    }
    return testTag;
  }

  private static void handleFailure(TestTag testTag, @Nullable Throwable t) {
    testTag.childTag = t instanceof AssertionError ? XMLConstants.FAILURE : XMLConstants.ERROR;
    if (t != null) {
      StringWriter sw = new StringWriter();
      PrintWriter pw = new PrintWriter(sw);
      t.printStackTrace(pw);
      testTag.message = t.getMessage();
      testTag.type = t.getClass().getName();
      testTag.stackTrace = sw.toString();
    }
  }

  /**
   * Adds a start tag when {@code hasChildElements} is {@code true}, and an empty tag when it is
   * {@code false}. Returns {@code hasChildElements}.
   */
  private boolean putElement(
      XMLStringBuffer xsb, String tagName, Properties attributes, boolean hasChildElements) {
    if (hasChildElements) {
      xsb.push(tagName, attributes);
    } else {
      xsb.addEmptyElement(tagName, attributes);
    }
    return hasChildElements;
  }

  /** Sets the property only when the value is not {@code null}. */
  private void safeSetProperty(Properties p, String key, @Nullable String value) {
    if (value != null) {
      p.setProperty(key, value);
    }
  }

  /**
   * Returns the time of the configuration methods in the list for the instance of a test. The lists
   * hold only the before and after method configuration methods that passed. It counts each
   * configuration method once. Then it removes the counted results from the list, so that the next
   * test of the instance does not count them again.
   *
   * <p>So the time is an approximation. It can come from a run of a configuration method other than
   * the one just before the test.
   */
  private long getNextConfiguration(
      ListMultiMap<Object, ITestResult> configurations, ITestResult tr) {
    long result = 0;

    List<ITestResult> confResults = configurations.get(tr.getInstance());
    Map<ITestNGMethod, ITestResult> seen = new HashMap<>();
    for (ITestResult r : confResults) {
      if (!seen.containsKey(r.getMethod())) {
        result += r.getEndMillis() - r.getStartMillis();
        seen.put(r.getMethod(), r);
      }
    }
    confResults.removeAll(seen.values());

    return result;
  }

  /**
   * Returns the name of the report file of a class. A subclass can override this method.
   *
   * @param cls the class.
   * @return {@code TEST-}, then the class name, then {@code .xml}.
   */
  protected String getFileName(Class cls) {
    return "TEST-" + cls.getName() + ".xml";
  }

  /**
   * Returns the name of the test case of a result. A subclass can override this method.
   *
   * @param tr the result.
   * @return the method name.
   */
  protected String getTestName(ITestResult tr) {
    return tr.getMethod().getMethodName();
  }

  private String formatTime(float time) {
    // JUnit reports need ASCII digits and a decimal point here, whatever the locale is.
    DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(Locale.ROOT);
    DecimalFormat format = new DecimalFormat("#.###", symbols);
    format.setMinimumFractionDigits(3);
    return format.format(time / 1000.0f);
  }

  private static class TestTag {
    final Properties properties;
    @Nullable String message;
    @Nullable String type;
    @Nullable String stackTrace;
    @Nullable String childTag;
    @Nullable String sysOut;

    TestTag(String className, String name) {
      properties = new Properties();
      properties.setProperty(XMLConstants.ATTR_CLASSNAME, className);
      properties.setProperty(XMLConstants.ATTR_NAME, name);
    }
  }

  private void addResults(Set<ITestResult> allResults, Map<Class<?>, Set<ITestResult>> out) {
    for (ITestResult tr : allResults) {
      Class<?> cls = tr.getTestClass().getRealClass();
      Set<ITestResult> l = out.computeIfAbsent(cls, k -> new HashSet<>());
      l.add(tr);
    }
  }

  private void addMapping(
      SetMultiMap<Class<?>, ITestNGMethod> mapping, Collection<ITestNGMethod> methods) {
    for (ITestNGMethod method : methods) {
      // A test method that the run left out did not run, whether a group, the suite file or
      // enabled = false left it out. The excluded methods also hold configuration methods, which
      // are not test cases. See GITHUB-1265.
      if (method.isTest()) {
        mapping.put(testClassOf(method), method);
      }
    }
  }

  // The results of a test method go under the test class that ran it, so an inherited method goes
  // under each class that has it. getRealClass() is the class that declares the method.
  private static Class<?> testClassOf(ITestNGMethod method) {
    ITestClass testClass = method.getTestClass();
    return testClass == null ? method.getRealClass() : testClass.getRealClass();
  }
}
