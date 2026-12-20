package org.testng.dataprovider.issue3895;

import org.testng.annotations.DataProvider;

/**
 * The data provider of {@link DynamicRetrySample}, named with {@code dataProviderDynamicClass}, so
 * TestNG loads this class in a loader of its own. Each call hands out the next number, counted in
 * a system property: a static field would start again at zero for every loader, and the test could
 * not tell a second call from a cached row.
 */
public class DynamicRetryDataProvider {

  public static final String CALLS_PROPERTY = "org.testng.dataprovider.issue3895.calls";

  @DataProvider(cacheDataForTestRetries = false)
  public static Object[][] dp() {
    int call = Integer.getInteger(CALLS_PROPERTY, 0) + 1;
    System.setProperty(CALLS_PROPERTY, Integer.toString(call));
    return new Object[][] {{call}};
  }
}
