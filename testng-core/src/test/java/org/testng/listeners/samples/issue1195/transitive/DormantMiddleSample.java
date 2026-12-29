package org.testng.listeners.samples.issue1195.transitive;

import org.testng.annotations.Factory;

/** A product of {@link DormantOuterSample} that itself declares an instance {@code @Factory}. */
public class DormantMiddleSample {

  @Factory
  public Object[] produce() {
    return new Object[] {new DormantLeafSample()};
  }
}
