package org.testng.reporters.jq;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import org.testng.ITestResult;
import org.testng.collections.ListMultiMap;
import org.testng.collections.Maps;

/** Test results grouped by test class. */
public class ResultsByClass {
  /** Orders results by the name of their method. */
  public static final Comparator<ITestResult> METHOD_NAME_COMPARATOR =
      Comparator.comparing(arg0 -> arg0.getMethod().getMethodName());

  private final ListMultiMap<Class<?>, ITestResult> m_results = Maps.newListMultiMap();

  /**
   * Adds a result to a class.
   *
   * @param c the class.
   * @param tr the result.
   */
  public void addResult(Class<?> c, ITestResult tr) {
    m_results.put(c, tr);
  }

  /**
   * Returns the results of a class, ordered by the name of their method. This method sorts the
   * stored list, and returns that list itself, not a copy. For a class without results, it stores
   * and returns a new empty list.
   *
   * @param c the class.
   * @return the results of the class.
   */
  public List<ITestResult> getResults(Class<?> c) {
    List<ITestResult> result = m_results.get(c);
    result.sort(METHOD_NAME_COMPARATOR);
    return result;
  }

  /**
   * Returns the classes that have results. The set is a copy, in no fixed order.
   *
   * @return the classes.
   */
  public Set<Class<?>> getClasses() {
    return m_results.keySet();
  }
}
