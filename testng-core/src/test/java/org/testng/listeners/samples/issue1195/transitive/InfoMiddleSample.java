package org.testng.listeners.samples.issue1195.transitive;

import org.testng.annotations.Factory;

/**
 * A product that {@link InfoOuterSample} returns in the {@link org.testng.IInstanceInfo} form, and
 * that itself declares an instance {@code @Factory}. It has no test method, so its class is part of
 * the run for its factory alone, and the class that its factory keeps in the run is two steps below
 * the outer class.
 */
public class InfoMiddleSample {

  @Factory
  public Object[] produce() {
    return new Object[] {new InfoLeafSample()};
  }
}
