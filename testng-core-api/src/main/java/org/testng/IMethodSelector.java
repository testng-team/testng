package org.testng;

import java.util.List;

/**
 * Decides whether a test method or a configuration method runs. A selector can add to the rules of
 * TestNG, or replace them. TestNG does not ask the selectors about some methods, for example about
 * a configuration method with {@code alwaysRun = true}.
 *
 * <p>TestNG asks the selectors in the order of their priorities, the lowest first. The answer of
 * the last selector that TestNG asks decides. A selector can stop the search, and then its own
 * answer decides. The selector of TestNG, which reads the groups and the {@code <include>} and
 * {@code <exclude>} tags, has the priority 10. So a selector with a priority from 0 to 9 that does
 * not stop the search does not decide.
 *
 * <p>When a selector has a negative priority, TestNG asks only the selectors with a negative
 * priority. So TestNG does not ask its own selector.
 */
public interface IMethodSelector {

  /**
   * Tells if a method runs.
   *
   * @param context the context of this search. TestNG creates a new context for each method. To
   *     stop TestNG from asking the selectors after this one, call {@link
   *     IMethodSelectorContext#setStopped(boolean)} with {@code true}. The map of {@link
   *     IMethodSelectorContext#getUserData()} can pass values to the selectors after this one.
   * @param method the method.
   * @param isTestMethod {@code true} for a test method, {@code false} for a configuration method.
   * @return {@code true} when the method runs.
   */
  boolean includeMethod(IMethodSelectorContext context, ITestNGMethod method, boolean isTestMethod);

  /**
   * Gives the selector the test methods of the {@code <test>}. A selector can use them, for example
   * to add the groups that the included methods depend on.
   *
   * <p>The list holds the test methods that TestNG found in the {@code <test>}, each bound to its
   * {@link ITestClass}. It is not the list of methods that the selectors let run. TestNG calls this
   * method before the first call of {@link #includeMethod}, also before the calls for the
   * configuration methods.
   *
   * @param testMethods the test methods that TestNG found.
   */
  void setTestMethods(List<ITestNGMethod> testMethods);
}
