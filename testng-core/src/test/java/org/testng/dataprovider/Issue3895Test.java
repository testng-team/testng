package org.testng.dataprovider;

import static org.assertj.core.api.Assertions.assertThat;

import org.testng.annotations.Test;
import org.testng.dataprovider.issue3895.DynamicRetryDataProvider;
import org.testng.dataprovider.issue3895.DynamicRetrySample;
import test.InvokedMethodNameListener;
import test.SimpleBaseTest;

/**
 * A data provider named with {@code dataProviderDynamicClass} that sets {@code
 * cacheDataForTestRetries = false} was ignored: after the data provider ran, TestNG set the data
 * provider of the test method to {@code null} so that the dynamic class could be unloaded, and a
 * retry read the missing data provider as "cache the row". The retry ran with the row of the first
 * try and the data provider was not called again, unlike with {@code dataProviderClass}.
 */
public class Issue3895Test extends SimpleBaseTest {

  @Test(description = "GITHUB-3895")
  public void aRetryAsksTheDynamicDataProviderAgainWhenItDoesNotCacheItsRow() {
    System.clearProperty(DynamicRetryDataProvider.CALLS_PROPERTY);
    DynamicRetrySample.SEEN.clear();
    try {
      InvokedMethodNameListener listener = run(DynamicRetrySample.class);

      assertThat(System.getProperty(DynamicRetryDataProvider.CALLS_PROPERTY)).isEqualTo("2");
      assertThat(DynamicRetrySample.SEEN).containsExactly(1, 2);
      assertThat(listener.getFailedMethodNames()).isEmpty();
      assertThat(listener.getSucceedMethodNames()).hasSize(1);
    } finally {
      System.clearProperty(DynamicRetryDataProvider.CALLS_PROPERTY);
    }
  }
}
