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
   * <p>The {@code ListenerComparator} of the user has the final say. TestNG uses this number when
   * there is no comparator, and for the listeners that the comparator finds equal.
   *
   * <p>At the end of a run, of a suite, of a {@code <test>} or of a method, TestNG calls the
   * listeners in the reverse order. So the first listener hears of the start before the others, and
   * of the end after them. {@link IClassListener} and {@link IDataProviderListener} are different:
   * TestNG calls them in the same order before and after.
   *
   * <p>Some listeners have a place that this number does not change:
   *
   * <ul>
   *   <li>TestNG does not use this number to order the {@link IReporter} implementations.
   *   <li>The listeners of an IDE (integrated development environment) come after all the others
   *       for the events of a run, of a suite, of a {@code <test>} and of a method.
   *   <li>TestNG calls {@link IExecutionListener#onExecutionStart()} at once on a listener that it
   *       finds after the run started, for example in a {@code @Listeners} annotation. The end of
   *       the run follows this number for that listener too.
   * </ul>
   *
   * <p>An {@link IMethodInterceptor} with a negative number runs before the interceptor of TestNG
   * that applies {@code preserve-order} or {@code group-by-instances}. The interceptor of TestNG
   * can then undo the order that yours returned.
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
