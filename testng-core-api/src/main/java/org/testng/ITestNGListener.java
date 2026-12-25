package org.testng;

/**
 * This is a marker interface for all objects that can be passed as a -listener argument.
 *
 * @author cbeust
 */
public interface ITestNGListener {

  /** @return - <code>true</code> if the current listener can be considered for execution. */
  default boolean isEnabled() {
    return true;
  }

  /**
   * Returns the place of this listener among the others of the same kind. The listener with the
   * lowest number comes first.
   *
   * <p>TestNG sorts the listeners by this number, then with the {@code ListenerComparator} of the
   * user. So the comparator orders only the listeners that return the same number. Without a
   * comparator, this method does not change the order of these listeners.
   *
   * <p>At the end of a suite, of a {@code <test>} or of a method, TestNG calls the listeners in the
   * reverse order. So the first listener hears of the start before the others, and of the end after
   * them. The exceptions are {@link IClassListener} and {@link IDataProviderListener}: TestNG calls
   * them in the same order before and after.
   *
   * <p>TestNG does not use this number to order the {@link IReporter} implementations. The
   * listeners of an IDE (integrated development environment) come after all the others for the
   * events of a suite, of a {@code <test>} and of a method, whatever they return here.
   *
   * <p>TestNG can call this method many times. Always return the same number.
   *
   * @return the place of this listener. The default is 0. Use a negative number to come before the
   *     listeners that do not override this method, and a positive number to come after them.
   * @since 8.0.0
   */
  default int listenerOrder() {
    return 0;
  }
}
