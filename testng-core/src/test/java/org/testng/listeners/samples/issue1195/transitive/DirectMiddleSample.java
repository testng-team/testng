package org.testng.listeners.samples.issue1195.transitive;

import org.testng.annotations.Factory;

/**
 * A product of {@link DirectOuterSample} that itself declares an instance {@code @Factory}. It has
 * no test method, so its class is part of the run for its factory alone, and the class that its
 * factory keeps in the run is two steps below the outer class.
 */
public class DirectMiddleSample {

  @Factory
  public Object[] produce() {
    return new Object[] {new DirectLeafSample()};
  }
}
