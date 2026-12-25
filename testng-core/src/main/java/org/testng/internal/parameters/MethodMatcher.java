package org.testng.internal.parameters;

/**
 * Checks whether a set of arguments fits the parameters of a method, and builds the arguments to
 * call it with.
 *
 * @author <a href="mailto:nitin.matrix@gmail.com">Nitin Verma</a>
 */
public interface MethodMatcher {
  /**
   * Checks whether the arguments fit the parameters of the method.
   *
   * @return {@code true} when the arguments fit.
   */
  boolean conforms();

  /**
   * Returns the arguments to call the method with. They include the values that TestNG injects. The
   * implementations in TestNG throw {@link MethodMatcherException} when the arguments do not fit.
   *
   * @return the arguments.
   */
  Object[] getConformingArguments();
}
