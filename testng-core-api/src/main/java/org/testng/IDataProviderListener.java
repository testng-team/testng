package org.testng;

import org.jspecify.annotations.Nullable;

/** A listener that TestNG calls before and after it calls a data provider. */
public interface IDataProviderListener extends ITestNGListener {

  /**
   * Called before TestNG calls a data provider. When the data provider has a retry, TestNG calls
   * this method before each try.
   *
   * @param dataProviderMethod the data provider.
   * @param method the test method or the factory that gets the rows.
   * @param iTestContext the current {@code <test>}.
   */
  default void beforeDataProviderExecution(
      IDataProviderMethod dataProviderMethod,
      ITestNGMethod method,
      @Nullable ITestContext iTestContext) {
    // not implemented
  }

  /**
   * Called after the data provider method returns. When the call fails, TestNG calls {@link
   * #onDataProviderFailure} in place of this method. A data provider that returns an iterator can
   * give its rows later.
   *
   * @param dataProviderMethod the data provider.
   * @param method the test method or the factory that gets the rows.
   * @param iTestContext the current {@code <test>}.
   */
  default void afterDataProviderExecution(
      IDataProviderMethod dataProviderMethod,
      ITestNGMethod method,
      @Nullable ITestContext iTestContext) {
    // not implemented
  }

  /**
   * Called when the call to a data provider method fails. For example, the method throws an
   * exception, or returns {@code null}. TestNG does not call this method when an iterator of the
   * data provider fails later, while TestNG reads the rows.
   *
   * @param method the test method or the factory of the data provider.
   * @param ctx the current {@code <test>}.
   * @param t a {@link RuntimeException}. When the data provider throws, {@link
   *     RuntimeException#getCause()} gives the exception that it threw.
   */
  default void onDataProviderFailure(
      ITestNGMethod method, @Nullable ITestContext ctx, RuntimeException t) {
    // not implemented
  }
}
