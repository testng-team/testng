package org.testng;

/**
 * A listener that TestNG calls before and after each call of a test method or a configuration
 * method. TestNG can also call it for a method that it skips.
 *
 * <p>For a method that TestNG skips before it calls these listeners, you can turn the calls off.
 * Use one of these:
 *
 * <ul>
 *   <li>{@code TestNG.alwaysRunListeners(false)}.
 *   <li>The command line option {@code -alwaysrunlisteners false}.
 * </ul>
 *
 * <p>For each of these methods, TestNG calls the form without the test context first, then the form
 * with it. When the first form throws, TestNG does not call the second one.
 */
public interface IInvokedMethodListener extends ITestNGListener {

  /**
   * Called before TestNG calls a method.
   *
   * @param method the call.
   * @param testResult the result of the call.
   */
  default void beforeInvocation(IInvokedMethod method, ITestResult testResult) {
    // not implemented
  }

  /**
   * Called after TestNG calls a method.
   *
   * @param method the call.
   * @param testResult the result of the call.
   */
  default void afterInvocation(IInvokedMethod method, ITestResult testResult) {
    // not implemented
  }

  /**
   * Called before TestNG calls a method. This form also gets the test context.
   *
   * @param method the call.
   * @param testResult the result of the call.
   * @param context the test context of the method.
   */
  default void beforeInvocation(
      IInvokedMethod method, ITestResult testResult, ITestContext context) {
    // not implemented
  }

  /**
   * Called after TestNG calls a method. This form also gets the test context.
   *
   * @param method the call.
   * @param testResult the result of the call.
   * @param context the test context of the method.
   */
  default void afterInvocation(
      IInvokedMethod method, ITestResult testResult, ITestContext context) {
    // not implemented
  }
}
