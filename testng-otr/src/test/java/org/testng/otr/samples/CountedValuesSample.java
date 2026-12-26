package org.testng.otr.samples;

import java.io.PrintWriter;
import java.util.concurrent.atomic.AtomicInteger;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/** Counts how often something renders its parameters and its exceptions. */
public class CountedValuesSample {

  public static final AtomicInteger rendered = new AtomicInteger();

  private static final class Value {
    @Override
    public String toString() {
      rendered.incrementAndGet();
      return "value";
    }
  }

  private static final class Failure extends RuntimeException {
    @Override
    public void printStackTrace(PrintWriter writer) {
      rendered.incrementAndGet();
    }
  }

  @DataProvider
  public Object[][] values() {
    return new Object[][] {{new Value()}, {new Value()}, {new Value()}};
  }

  @Test(dataProvider = "values")
  public void fails(Object value) {
    throw new Failure();
  }
}
