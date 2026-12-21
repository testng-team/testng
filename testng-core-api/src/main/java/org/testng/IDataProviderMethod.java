package org.testng;

import java.lang.reflect.Method;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A data provider method, with the values of its {@link org.testng.annotations.DataProvider}. */
public interface IDataProviderMethod {
  /**
   * Returns the object that TestNG calls the data provider on.
   *
   * @return the object, or {@code null}. It is {@code null} when TestNG has no object for the data
   *     provider, or has released it as {@link #getMethod()} describes. A static data provider can
   *     have an object too.
   */
  @Nullable
  Object getInstance();

  /**
   * Returns the data provider method.
   *
   * <p>A test can name the class of its data provider with {@code dataProviderDynamicClass}. For
   * such a data provider, TestNG sets the method and the object to {@code null} after the data
   * provider returns. Then the Java virtual machine can unload the class.
   *
   * @return the method, or {@code null} when TestNG has released it.
   */
  @Nullable
  Method getMethod();

  /**
   * Returns the name of this data provider.
   *
   * @return the name.
   */
  String getName();

  /**
   * Tells whether TestNG runs the rows of this data provider in parallel.
   *
   * @return true to run the rows in parallel.
   */
  boolean isParallel();

  /**
   * Returns the places of the rows to run.
   *
   * @return the places of the rows, counted from 0. An empty list does not limit the rows. The
   *     invocation numbers of the test method, for example from {@code testng-failed.xml}, can
   *     still limit them.
   */
  List<Integer> getIndices();

  /**
   * Returns the {@code propagateFailureAsTestFailure} value of this data provider. When it is true,
   * TestNG can report the test method as failed, not skipped, when its data provider fails.
   *
   * @return the value. The default is false.
   */
  default boolean propagateFailureAsTestFailure() {
    return false;
  }

  /**
   * Returns the class that decides whether TestNG calls a failed data provider again.
   *
   * @return the class. The default is {@link IRetryDataProvider.DisableDataProviderRetries}, which
   *     turns off the retries.
   */
  default Class<? extends IRetryDataProvider> retryUsing() {
    return IRetryDataProvider.DisableDataProviderRetries.class;
  }

  /**
   * Tells whether a retry of a failed test method uses the row of the first try.
   *
   * @return true to use the row of the first try. False to call the data provider again, but TestNG
   *     ignores false for a data provider of a {@code dataProviderDynamicClass} (GITHUB-3895). The
   *     default is true.
   */
  default boolean cacheDataForTestRetries() {
    return true;
  }
}
