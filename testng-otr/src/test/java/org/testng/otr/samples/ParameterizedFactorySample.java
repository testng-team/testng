package org.testng.otr.samples;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Factory;
import org.testng.annotations.Test;

/** Two instances of a factory. Each one runs the two rows of a data provider. */
public class ParameterizedFactorySample {

  private final String currency;

  @Factory(dataProvider = "currencies")
  public ParameterizedFactorySample(String currency) {
    this.currency = currency;
  }

  @DataProvider
  public static Object[][] currencies() {
    return new Object[][] {{"EUR"}, {"USD"}};
  }

  @DataProvider
  public Object[][] amounts() {
    return new Object[][] {{1, "one"}, {2, "two"}};
  }

  @Test(dataProvider = "amounts")
  public void converts(int amount, String text) {
    if (currency.isEmpty() || text.isEmpty() || amount == 0) {
      throw new AssertionError();
    }
  }

  /** TestNG orders the instances by this text. The default text changes in each run. */
  @Override
  public String toString() {
    return currency;
  }
}
