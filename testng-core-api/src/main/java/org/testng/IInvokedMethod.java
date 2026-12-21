package org.testng;

/**
 * A call of a test method or a configuration method. TestNG can also create one for a method that
 * it skips. The {@link IInvokedMethodListener} listeners get these objects. {@link
 * ISuite#getAllInvokedMethods()} returns them too.
 *
 * <p><b>Only TestNG implements this interface.</b>
 */
public interface IInvokedMethod {

  /**
   * Tells if the method is a test method.
   *
   * @return {@code true} for a test method.
   */
  boolean isTestMethod();

  /**
   * Tells if the method is a configuration method.
   *
   * @return {@code true} for a configuration method, such as a {@code @BeforeMethod} method.
   */
  boolean isConfigurationMethod();

  /**
   * Returns the method of the call.
   *
   * @return the test method or the configuration method.
   */
  ITestNGMethod getTestMethod();

  /**
   * Returns the result of the call.
   *
   * @return the result.
   */
  ITestResult getTestResult();

  /**
   * Returns the time of the call.
   *
   * @return the time, in milliseconds. For a method that ran, it is the time when TestNG started
   *     the call.
   */
  long getDate();
}
