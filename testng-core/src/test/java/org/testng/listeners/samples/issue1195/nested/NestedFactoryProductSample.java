package org.testng.listeners.samples.issue1195.nested;

import org.testng.annotations.Factory;

/**
 * A product of a factory that returns {@link org.testng.IInstanceInfo} and that itself declares an
 * instance {@code @Factory}. Discovery receives it inside the wrapper that carries the factory data
 * of the result slot, and the nested factory runs on the instance that the wrapper holds.
 */
public class NestedFactoryProductSample {

  @Factory
  public Object[] produce() {
    return new Object[] {new NestedMadeSample()};
  }
}
