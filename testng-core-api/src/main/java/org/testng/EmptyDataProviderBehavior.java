package org.testng;

/**
 * What TestNG does with a test method when its {@link org.testng.annotations.DataProvider} returns
 * no row, as an empty array or an empty iterator. A data provider counts as empty too when its
 * {@code indices}, or the invocation numbers of a run again, leave out each row that it returns.
 *
 * <p>Set it with {@code TestNG.setEmptyDataProviderBehavior} or the {@code
 * -emptydataproviderbehavior} option.
 */
public enum EmptyDataProviderBehavior {
  /** TestNG ignores the test method. It gives the method no {@link ITestResult}. */
  IGNORE,

  /**
   * TestNG gives the test method one {@link ITestResult} with the status {@link ITestResult#SKIP},
   * and calls {@link ITestListener#onTestSkipped(ITestResult)}. This is the default.
   */
  SKIP
}
