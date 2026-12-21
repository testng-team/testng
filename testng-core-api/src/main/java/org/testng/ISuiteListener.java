package org.testng;

/**
 * A listener that TestNG calls when a suite starts and when it ends.
 *
 * @author Cedric Beust, Aug 6, 2004
 */
public interface ISuiteListener extends ITestNGListener {
  /**
   * Called before TestNG runs a suite, before the {@code @BeforeSuite} methods.
   *
   * @param suite the suite.
   */
  default void onStart(ISuite suite) {
    // not implemented
  }

  /**
   * Called after TestNG runs a suite, after the {@code @AfterSuite} methods.
   *
   * @param suite the suite.
   */
  default void onFinish(ISuite suite) {
    // not implemented
  }
}
