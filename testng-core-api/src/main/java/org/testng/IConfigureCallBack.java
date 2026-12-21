package org.testng;

/**
 * The callback that TestNG gives to {@link IConfigurable#run(IConfigureCallBack, ITestResult)}. The
 * hook calls {@link #runConfigurationMethod(ITestResult)} to run the configuration method.
 *
 * <p><b>Only TestNG implements this interface.</b>
 *
 * @see org.testng.IConfigurable
 * @author cbeust Sep 07, 2010
 */
public interface IConfigureCallBack {

  /**
   * Runs the configuration method that TestNG called the hook for.
   *
   * <p>This method does not throw when the configuration method fails. It sets the failure on
   * {@code testResult}, so that the hook can read it with {@link ITestResult#getThrowable()}. When
   * the configuration method throws, the failure is the {@link
   * java.lang.reflect.InvocationTargetException} of reflection. TestNG can report the failure after
   * {@code run} returns.
   *
   * @param testResult the result that gets the failure of the configuration method.
   */
  void runConfigurationMethod(ITestResult testResult);

  /**
   * Returns the arguments of the configuration method.
   *
   * @return the arguments that TestNG passes to the configuration method.
   */
  Object[] getParameters();
}
