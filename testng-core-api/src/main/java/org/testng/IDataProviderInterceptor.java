package org.testng;

import java.util.Iterator;
import org.jspecify.annotations.Nullable;

/**
 * A listener that can change the rows of a data provider before TestNG runs a test method with
 * them.
 *
 * <p>The listener can reach TestNG through a {@code @Listeners} annotation, the {@code <listeners>}
 * tag of the suite file, {@code TestNG.addListener} or ServiceLoader.
 */
public interface IDataProviderInterceptor extends ITestNGListener {

  /**
   * Changes the rows of a data provider.
   *
   * <p>{@code original} can hold {@code null} rows. A {@code null} row marks a row that TestNG does
   * not run. {@code @DataProvider(indices = ...)} leaves out such rows. So do the invocation
   * numbers of a {@code <include>} tag, for example in {@code testng-failed.xml}. The {@code null}
   * row keeps the place of the row. So for a test method, the rows that run keep the numbers that
   * the data provider gave them.
   *
   * <p>An interceptor can pass the {@code null} rows on, or drop them. When it drops, adds or moves
   * rows, TestNG numbers the rows as the interceptor returns them. Reports and {@code
   * testng-failed.xml} then use those numbers.
   *
   * @param original the rows of the data provider.
   * @param dataProviderMethod the data provider.
   * @param method the test method or the factory that gets the rows.
   * @param iTestContext the current {@code <test>}.
   * @return the rows that TestNG uses.
   */
  Iterator<Object @Nullable []> intercept(
      Iterator<Object @Nullable []> original,
      IDataProviderMethod dataProviderMethod,
      ITestNGMethod method,
      @Nullable ITestContext iTestContext);
}
