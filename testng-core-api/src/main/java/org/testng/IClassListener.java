package org.testng;

/**
 * A listener that TestNG calls next to the before-class and after-class methods of the test
 * classes. TestNG can call it for each instance of a class. So a class with several
 * {@code @Factory} instances can get several calls.
 */
public interface IClassListener extends ITestNGListener {

  /**
   * Called before the before-class methods of an instance run. The default does nothing.
   *
   * @param testClass the test class.
   */
  default void onBeforeClass(ITestClass testClass) {
    // not implemented
  }

  /**
   * Called when the last test method of an instance ends. By default, it runs before the
   * after-class methods of the instance. When the system property {@code
   * testng.listener.execution.symmetric} is {@code true}, it runs after them. The default does
   * nothing.
   *
   * @param testClass the test class.
   */
  default void onAfterClass(ITestClass testClass) {
    // not implemented
  }
}
