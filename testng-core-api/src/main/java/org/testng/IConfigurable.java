package org.testng;

/**
 * A hook that TestNG calls in place of a configuration method. To run the configuration method,
 * {@code run} calls {@link IConfigureCallBack#runConfigurationMethod(ITestResult)}.
 *
 * <p>TestNG uses the test instance as the hook when the class that declares the configuration
 * method implements this interface. Otherwise it uses a listener that implements this interface,
 * when one is registered. TestNG keeps one such listener.
 *
 * <p>So the test instance is not the hook for a configuration method that its class inherits from a
 * superclass that does not implement this interface. A registered listener can still be the hook
 * for it (GITHUB-3893).
 *
 * <p>When {@code run} neither runs the configuration method nor sets a final status on the result,
 * TestNG can report a {@link ConfigurationNotInvokedException}.
 *
 * @author cbeust Sep 07, 2010
 */
public interface IConfigurable extends ITestNGListener {

  /**
   * Runs in place of a configuration method.
   *
   * @param callBack the object that runs the configuration method.
   * @param testResult the result of the configuration method.
   */
  void run(IConfigureCallBack callBack, ITestResult testResult);
}
