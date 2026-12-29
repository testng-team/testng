package org.testng.listeners.samples.issue1195.inherited;

import org.testng.annotations.Factory;
import org.testng.listeners.samples.issue1195.factory.MixedMadeSample;

/** A class that declares the factory that its subclass inherits. It has no test method. */
public class InheritedFactoryBase {

  @Factory
  public Object[] instances() {
    return new Object[] {new MixedMadeSample()};
  }
}
