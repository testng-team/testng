package test.junitreports.issue421;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class DataProviderRowsSample {

  @DataProvider
  public Object[][] rows() {
    return new Object[][] {
      {"one"}, {"two"}, {"three"}, {"four"}, {"five"}, {"six"}, {"seven"}, {"eight"}
    };
  }

  @Test(dataProvider = "rows")
  public void row(String name) {}
}
