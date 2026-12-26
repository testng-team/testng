package org.testng.otr.samples;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/** Values that are hard to write to XML, or that throw when something reads them. */
public class HostileValuesSample {

  private static final class Broken {
    @Override
    public String toString() {
      throw new IllegalStateException("toString");
    }
  }

  private static final class BrokenException extends RuntimeException {
    @Override
    public String getMessage() {
      throw new IllegalStateException("getMessage");
    }
  }

  @DataProvider
  public Object[][] values() {
    return new Object[][] {
      {new Broken()}, {null}, {new int[] {1, 2}}, {"<&\"]]>\u0000\uD800"}, {"x".repeat(2000)}
    };
  }

  @Test(dataProvider = "values")
  public void parameter(Object value) {}

  @Test
  public void message() {
    throw new AssertionError("]]> \u0000 \uD800 <a>");
  }

  @Test
  public void brokenException() {
    throw new BrokenException();
  }
}
