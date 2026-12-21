package org.testng;

/**
 * Decides whether TestNG calls a failed data provider again. The {@code retryUsing} attribute of
 * the {@code @DataProvider} annotation names the class.
 */
public interface IRetryDataProvider {

  /**
   * Tells if TestNG calls the data provider again. TestNG calls this method when a call of the data
   * provider fails, for example when it throws or returns {@code null}.
   *
   * @param dataProvider the data provider that failed.
   * @return {@code true} to call the data provider again.
   */
  boolean retry(IDataProviderMethod dataProvider);

  /**
   * The default value of {@code retryUsing}. With it, TestNG does not call a failed data provider
   * again.
   */
  class DisableDataProviderRetries implements IRetryDataProvider {

    @Override
    public boolean retry(IDataProviderMethod dataProvider) {
      return false;
    }
  }
}
