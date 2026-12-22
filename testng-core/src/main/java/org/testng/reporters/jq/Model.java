package org.testng.reporters.jq;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.testng.IResultMap;
import org.testng.ISuite;
import org.testng.ISuiteResult;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.collections.ListMultiMap;
import org.testng.collections.Maps;
import org.testng.collections.SetMultiMap;
import org.testng.internal.reporters.ParameterSnapshots;

/**
 * The data of the HTML report. The constructor reads the passed, failed and skipped test results of
 * the suites once. It leaves out the results that failed within the success percentage.
 *
 * <p>{@link #getMethodsInGroup(ISuite, String)} gives the methods of one suite in a group. The
 * group panel of a suite reads that overload, so two suites that use the same group name do not
 * list each other's methods. See GITHUB-3866. {@link #getMethodsInGroup(String)} keeps the older
 * behaviour: it uses only the name of the group, so it gives the union of the methods of every
 * suite in that group.
 */
public class Model {
  private final ListMultiMap<ISuite, ITestResult> m_model = Maps.newListMultiMap();
  private final List<ISuite> m_suites;
  private final Map<String, String> m_testTags = new HashMap<>();
  private final Map<ITestResult, String> m_testResultMap = new HashMap<>();
  private final Map<ISuite, ResultsByClass> m_failedResultsByClass = new HashMap<>();
  private final Map<ISuite, ResultsByClass> m_skippedResultsByClass = new HashMap<>();
  private final Map<ISuite, ResultsByClass> m_passedResultsByClass = new HashMap<>();
  private final List<ITestResult> m_allFailedResults = new ArrayList<>();
  // Holds "failed" or "skipped" for a suite with such a result. A suite with neither has no entry.
  // getStatusForSuite reads that as "passed".
  private final Map<String, String> m_statusBySuiteName = new HashMap<>();
  private final SetMultiMap<String, String> m_groupsBySuiteName = Maps.newSetMultiMap();
  // Keyed by suite first: two suites may use the same group name for different methods, and
  // the group panel of a suite must list only that suite's methods.
  private final Map<ISuite, SetMultiMap<String, String>> m_methodsBySuiteAndGroup = new HashMap<>();

  /**
   * Reads the results of the suites.
   *
   * @param suites the suites of the run.
   */
  public Model(List<ISuite> suites) {
    m_suites = suites;
    init();
  }

  /**
   * Returns the suites of the run.
   *
   * @return the list that the constructor got.
   */
  public List<ISuite> getSuites() {
    return m_suites;
  }

  private void init() {
    int testCounter = 0;
    for (ISuite suite : m_suites) {
      List<ITestResult> passed = new ArrayList<>();
      List<ITestResult> failed = new ArrayList<>();
      List<ITestResult> skipped = new ArrayList<>();
      Map<String, ISuiteResult> suiteResults = suite.getResults();
      for (ISuiteResult sr : suiteResults.values()) {
        ITestContext context = sr.getTestContext();
        m_testTags.put(context.getName(), "test-" + testCounter++);
        failed.addAll(context.getFailedTests().getAllResults());
        skipped.addAll(context.getSkippedTests().getAllResults());
        passed.addAll(context.getPassedTests().getAllResults());
        IResultMap[] map =
            new IResultMap[] {
              context.getFailedTests(), context.getSkippedTests(), context.getPassedTests()
            };
        for (IResultMap m : map) {
          for (ITestResult tr : m.getAllResults()) {
            m_testResultMap.put(tr, getTestResultName(tr));
          }
        }
      }

      // Read the passed, then the skipped, then the failed results. So "failed" replaces
      // "skipped" as the status of the suite.

      // Passed
      {
        ResultsByClass rbc = new ResultsByClass();
        for (ITestResult tr : passed) {
          rbc.addResult(tr.getTestClass().getRealClass(), tr);
          updateGroups(suite, tr);
        }
        m_passedResultsByClass.put(suite, rbc);
      }

      // Skipped
      {
        ResultsByClass rbc = new ResultsByClass();
        for (ITestResult tr : skipped) {
          m_statusBySuiteName.put(suite.getName(), "skipped");
          rbc.addResult(tr.getTestClass().getRealClass(), tr);
          updateGroups(suite, tr);
        }
        m_skippedResultsByClass.put(suite, rbc);
      }

      // Failed
      {
        ResultsByClass rbc = new ResultsByClass();
        for (ITestResult tr : failed) {
          m_statusBySuiteName.put(suite.getName(), "failed");
          rbc.addResult(tr.getTestClass().getRealClass(), tr);
          m_allFailedResults.add(tr);
          updateGroups(suite, tr);
        }
        m_failedResultsByClass.put(suite, rbc);
      }

      m_model.putAll(suite, failed);
      m_model.putAll(suite, skipped);
      m_model.putAll(suite, passed);
    }
  }

  private void updateGroups(ISuite suite, ITestResult tr) {
    ITestNGMethod method = tr.getMethod();
    String[] groups = method.getGroups();
    m_groupsBySuiteName.putAll(suite.getName(), Arrays.asList(groups));
    SetMultiMap<String, String> methodsByGroup =
        m_methodsBySuiteAndGroup.computeIfAbsent(suite, s2 -> Maps.newSetMultiMap());
    for (String group : groups) {
      methodsByGroup.put(group, method.getMethodName());
    }
  }

  /**
   * Returns the failed test results of a suite, grouped by class.
   *
   * @param suite the suite.
   * @return the results. For a suite that this model does not hold, an empty object.
   */
  public ResultsByClass getFailedResultsByClass(ISuite suite) {
    return resultsByClass(m_failedResultsByClass, suite);
  }

  /**
   * Returns the skipped test results of a suite, grouped by class.
   *
   * @param suite the suite.
   * @return the results. For a suite that this model does not hold, an empty object.
   */
  public ResultsByClass getSkippedResultsByClass(ISuite suite) {
    return resultsByClass(m_skippedResultsByClass, suite);
  }

  /**
   * Returns the passed test results of a suite, grouped by class.
   *
   * @param suite the suite.
   * @return the results. For a suite that this model does not hold, an empty object.
   */
  public ResultsByClass getPassedResultsByClass(ISuite suite) {
    return resultsByClass(m_passedResultsByClass, suite);
  }

  // init() adds each suite to all three maps. So a suite that the model does not hold gets an
  // empty result here, not null. In the same way, getStatusForSuite gives "passed" for an unknown
  // suite name.
  private static ResultsByClass resultsByClass(
      Map<ISuite, ResultsByClass> resultsBySuite, ISuite suite) {
    ResultsByClass results = resultsBySuite.get(suite);
    return results != null ? results : new ResultsByClass();
  }

  /**
   * Returns the name of the anchor of a result. See {@link #getTestResultName}.
   *
   * @param tr the result.
   * @return the name for a result that this model holds, or {@code null} for any other result.
   */
  public @Nullable String getTag(ITestResult tr) {
    return m_testResultMap.get(tr);
  }

  /**
   * Returns the test results of a suite: the failed, then the skipped, then the passed.
   *
   * @param suite the suite.
   * @return the stored list itself. For a suite that this model does not hold, an empty list.
   */
  public List<ITestResult> getTestResults(ISuite suite) {
    return m_model.get(suite);
  }

  private static String getMethodName(String name) {
    if (name == null) {
      return "";
    }
    return name;
  }

  /**
   * Returns a name for a result: the method name, followed by the values that the invocation ran
   * with, in parentheses, when there are any. When the values are longer than 100 characters, it
   * cuts them and adds "...". When TestNG holds a snapshot, the values are as they were when the
   * invocation started. See {@link ParameterSnapshots#reportedParametersOf(ParameterSnapshots,
   * ITestResult)}.
   *
   * <p>The panels use it for configuration methods as well as test methods. {@code
   * ChronologicalPanel} names each invoked method with it. {@code NavigatorPanel} and {@code
   * ReporterPanel} name the test results with it, and {@code SuitePanel} uses it as an anchor.
   *
   * @param tr the result.
   * @return the name.
   */
  public static String getTestResultName(ITestResult tr) {
    StringBuilder result = new StringBuilder(getMethodName(tr.getMethod().getMethodName()));
    List<String> values = ParameterSnapshots.reportedPlainValuesOf(tr);
    if (!values.isEmpty()) {
      String joined = String.join(", ", values);
      result
          .append("(")
          .append(joined.length() > 100 ? joined.substring(0, 100) + "..." : joined)
          .append(")");
    }

    return result.toString();
  }

  /**
   * Returns the failed test results of all suites.
   *
   * @return the stored list itself.
   */
  public List<ITestResult> getAllFailedResults() {
    return m_allFailedResults;
  }

  /**
   * Returns the file name of the image for a status.
   *
   * @param tagClass the status, for example {@code "failed"}.
   * @return the status followed by {@code .png}.
   */
  public static String getImage(String tagClass) {
    return tagClass + ".png";
  }

  /**
   * Returns the status of a suite: {@code "failed"} when a test result failed, else {@code
   * "skipped"} when one was skipped, else {@code "passed"}.
   *
   * @param suiteName the name of the suite.
   * @return the status. An unknown name gives {@code "passed"}.
   */
  public String getStatusForSuite(String suiteName) {
    String result = m_statusBySuiteName.get(suiteName);
    return result != null ? result : "passed";
  }

  /**
   * Returns the groups of the test methods that have results in a suite.
   *
   * @param name the name of the suite.
   * @return a new sorted list.
   */
  public List<String> getGroups(String name) {
    List<String> result = new ArrayList<>(m_groupsBySuiteName.get(name));
    result.sort(Comparator.naturalOrder());
    return result;
  }

  /**
   * Returns the names of the test methods of a suite in a group. It holds each name once. Two
   * methods with the same name in different classes give one entry. The group panel of a suite
   * reads this overload, so it lists only the methods of its own suite.
   *
   * @param suite the suite.
   * @param groupName the name of the group.
   * @return a new sorted list. For a suite that this model does not hold, an empty list.
   */
  public List<String> getMethodsInGroup(ISuite suite, String groupName) {
    SetMultiMap<String, String> methodsByGroup = m_methodsBySuiteAndGroup.get(suite);
    if (methodsByGroup == null) {
      return new ArrayList<>();
    }
    List<String> result = new ArrayList<>(methodsByGroup.get(groupName));
    result.sort(Comparator.naturalOrder());
    return result;
  }

  /**
   * Returns the names of the test methods in a group. It collects them from the results of all
   * suites, and holds each name once. So the list can hold methods of other suites. Two methods
   * with the same name in different classes give one entry. For the methods of one suite, see
   * {@link #getMethodsInGroup(ISuite, String)}.
   *
   * @param groupName the name of the group.
   * @return a new sorted list.
   */
  public List<String> getMethodsInGroup(String groupName) {
    Set<String> methods = new HashSet<>();
    for (SetMultiMap<String, String> methodsByGroup : m_methodsBySuiteAndGroup.values()) {
      methods.addAll(methodsByGroup.get(groupName));
    }
    List<String> result = new ArrayList<>(methods);
    result.sort(Comparator.naturalOrder());
    return result;
  }

  /**
   * Returns the passed, failed and skipped test results of a suite. It reads them from the suite,
   * not from this model.
   *
   * @param suite the suite.
   * @return a new list.
   */
  public List<ITestResult> getAllTestResults(ISuite suite) {
    return getAllTestResults(suite, true /* tests only */);
  }

  /**
   * Returns the passed, failed and skipped test results of a suite. It reads them from the suite,
   * not from this model.
   *
   * @param suite the suite.
   * @param testsOnly when {@code false}, it also adds the results of the configuration methods.
   * @return a new list.
   */
  public List<ITestResult> getAllTestResults(ISuite suite, boolean testsOnly) {
    List<ITestResult> result = new ArrayList<>();
    for (ISuiteResult sr : suite.getResults().values()) {
      result.addAll(sr.getTestContext().getPassedTests().getAllResults());
      result.addAll(sr.getTestContext().getFailedTests().getAllResults());
      result.addAll(sr.getTestContext().getSkippedTests().getAllResults());
      if (!testsOnly) {
        result.addAll(sr.getTestContext().getPassedConfigurations().getAllResults());
        result.addAll(sr.getTestContext().getFailedConfigurations().getAllResults());
        result.addAll(sr.getTestContext().getSkippedConfigurations().getAllResults());
      }
    }
    return result;
  }
}
