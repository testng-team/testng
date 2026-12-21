package org.testng;

import org.jspecify.annotations.Nullable;

/**
 * A listener for the events of the configuration methods.
 *
 * <p>Each event has two methods, one without the test method and one with it. TestNG calls both,
 * first the one without it. So a listener that implements both gets each event twice. Each method
 * does nothing by default.
 */
public interface IConfigurationListener extends ITestNGListener {

  /**
   * Called when a configuration method passes.
   *
   * @param tr the result of the configuration method.
   */
  default void onConfigurationSuccess(ITestResult tr) {
    // not implemented
  }

  /**
   * Called when a configuration method passes.
   *
   * @param tr the result of the configuration method.
   * @param tm the test method that the configuration method runs for, or {@code null}.
   */
  default void onConfigurationSuccess(ITestResult tr, @Nullable ITestNGMethod tm) {
    // not implemented
  }

  /**
   * Called when a configuration method fails.
   *
   * @param tr the result of the configuration method.
   */
  default void onConfigurationFailure(ITestResult tr) {
    // not implemented
  }

  /**
   * Called when a configuration method fails.
   *
   * @param tr the result of the configuration method.
   * @param tm the test method that the configuration method runs for, or {@code null}.
   */
  default void onConfigurationFailure(ITestResult tr, @Nullable ITestNGMethod tm) {
    // not implemented
  }

  /**
   * Called when TestNG skips a configuration method.
   *
   * @param tr the result of the configuration method.
   */
  default void onConfigurationSkip(ITestResult tr) {
    // not implemented
  }

  /**
   * Called when TestNG skips a configuration method.
   *
   * @param tr the result of the configuration method.
   * @param tm the test method that the configuration method runs for, or {@code null}.
   */
  default void onConfigurationSkip(ITestResult tr, @Nullable ITestNGMethod tm) {
    // not implemented
  }

  /**
   * Called before the other events of a configuration method.
   *
   * @param tr the result of the configuration method.
   */
  default void beforeConfiguration(ITestResult tr) {
    // not implemented
  }

  /**
   * Called before the other events of a configuration method.
   *
   * @param tr the result of the configuration method.
   * @param tm the test method that the configuration method runs for, or {@code null}.
   */
  default void beforeConfiguration(ITestResult tr, @Nullable ITestNGMethod tm) {
    // not implemented
  }
}
