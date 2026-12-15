package org.testng.dependent.samples.issue3805;

import org.testng.SkipException;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/** Row 1 passes. Row 2 is skipped, and it is not retried. */
public class SkippedRowSample {

  @DataProvider
  public Object[][] rows() {
    return new Object[][] {{1}, {2}};
  }

  @Test(dataProvider = "rows", groups = "upstream")
  public void upstream(int row) {
    if (row == 2) {
      throw new SkipException("row 2 is skipped");
    }
  }

  @Test(dependsOnMethods = "upstream")
  public void dependent() {}

  @Test(dependsOnGroups = "upstream")
  public void groupDependent() {}
}
