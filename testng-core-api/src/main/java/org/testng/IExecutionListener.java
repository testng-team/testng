package org.testng;

/**
 * A listener that TestNG calls when a run starts and when it ends.
 *
 * <p>TestNG keeps one listener of each class. It ignores a second listener of the same class.
 */
public interface IExecutionListener extends ITestNGListener {

  /**
   * Called when a run starts. For a listener that TestNG has before the run, TestNG calls this
   * method before it runs the suites. For a listener that a {@code @Listeners} annotation names,
   * TestNG calls it when it reads the annotation.
   */
  default void onExecutionStart() {
    // not implemented
  }

  /**
   * Called when a run ends, after TestNG runs the suites and writes the reports. TestNG can skip
   * this method when the run ends with an exception. For example, when this method of one listener
   * throws, TestNG does not call it on the listeners after that one (GITHUB-3904).
   */
  default void onExecutionFinish() {
    // not implemented
  }
}
