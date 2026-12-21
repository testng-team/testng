package org.testng;

import java.util.Collection;
import java.util.Set;

/** A set of test results, for example the results of the passed tests of a {@code <test>}. */
public interface IResultMap {

  /**
   * Adds a result.
   *
   * @param result the result.
   */
  void addResult(ITestResult result);

  /**
   * Returns the results of a method.
   *
   * @param method the method.
   * @return the results of the method.
   */
  Set<ITestResult> getResults(ITestNGMethod method);

  /**
   * Returns all the results.
   *
   * @return the results.
   */
  Set<ITestResult> getAllResults();

  /**
   * Removes the results of a method.
   *
   * @param m the method.
   */
  void removeResult(ITestNGMethod m);

  /**
   * Removes a result.
   *
   * @param r the result.
   */
  void removeResult(ITestResult r);

  /**
   * Returns the methods that have a result in this map.
   *
   * @return the methods.
   */
  Collection<ITestNGMethod> getAllMethods();

  /**
   * Returns the number of results.
   *
   * @return the number of results.
   */
  int size();
}
