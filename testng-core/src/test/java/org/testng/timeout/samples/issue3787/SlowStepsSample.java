package org.testng.timeout.samples.issue3787;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/**
 * Its data provider and {@link SlowSuccessListener} each take longer than the time-out of the
 * method, and less than the XML time-out of the test.
 */
public class SlowStepsSample {

  @DataProvider
  public static Object[][] rows() throws InterruptedException {
    Thread.sleep(1500);
    return new Object[][] {{1}, {2}};
  }

  @Test(timeOut = 1000, dataProvider = "rows")
  public void a(int row) {}
}
