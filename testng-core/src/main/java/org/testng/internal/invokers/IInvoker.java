package org.testng.internal.invokers;

/**
 * Gives the two invokers of a {@code <test>}: one that runs test methods, and one that runs
 * configuration methods.
 *
 * @author <a href="mailto:cedric@beust.com">Cedric Beust</a>
 */
public interface IInvoker {

  /**
   * Returns the invoker that runs test methods.
   *
   * @return the test invoker.
   */
  ITestInvoker getTestInvoker();

  /**
   * Returns the invoker that runs configuration methods.
   *
   * @return the configuration invoker.
   */
  IConfigInvoker getConfigInvoker();
}
