package org.testng;

/**
 * The exception of a configuration method that an {@link IConfigurable} did not run. TestNG can
 * report the configuration method as failed, with this exception, when all of these are true:
 *
 * <ul>
 *   <li>TestNG calls the configuration method through an {@link IConfigurable}.
 *   <li>The {@code run} method of the {@link IConfigurable} does not call {@link
 *       IConfigureCallBack#runConfigurationMethod(ITestResult)}.
 *   <li>After {@code run} returns, the status of the result is still {@link ITestResult#CREATED} or
 *       {@link ITestResult#STARTED}.
 *   <li>The system property {@code testng.ignore.callback.skip} is not {@code true}.
 * </ul>
 */
public class ConfigurationNotInvokedException extends TestNGException {

  /**
   * Creates the exception. The message names the configuration method and the final statuses.
   *
   * @param tm the configuration method that did not run.
   */
  public ConfigurationNotInvokedException(ITestNGMethod tm) {
    super(
        tm.getQualifiedName()
            + " defines a callback via "
            + IConfigurable.class.getName()
            + " but neither the callback was invoked nor the status was altered to "
            + String.join("|", ITestResult.finalStatuses()));
  }
}
