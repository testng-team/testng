package org.testng;

import org.jspecify.annotations.Nullable;

/**
 * A test method, together with the test instance that TestNG calls it on. A {@link
 * IMethodInterceptor} gets and returns these objects.
 */
public interface IMethodInstance {

  /**
   * Returns the test method.
   *
   * @return the test method.
   */
  ITestNGMethod getMethod();

  /**
   * Returns the test instance.
   *
   * @return the test instance, or {@code null} when the method has none. In the list that an
   *     interceptor returns, TestNG reads only {@link #getMethod()}.
   */
  @Nullable
  Object getInstance();
}
