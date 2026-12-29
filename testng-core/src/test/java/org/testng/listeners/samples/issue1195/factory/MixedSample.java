package org.testng.listeners.samples.issue1195.factory;

import org.testng.annotations.Factory;
import org.testng.annotations.Listeners;
import org.testng.annotations.Test;
import org.testng.listeners.issue1195.InterceptorOfMixedClass;

/**
 * A class that carries a test method the run leaves out, and a {@code @Factory} whose instances the
 * run keeps. Producing the tests of the run keeps the class in it: its listener stays, and the
 * listener factory that its annotation declares stays the factory of the run.
 */
@Listeners({InterceptorOfMixedClass.class, MixedListenerFactory.class})
public class MixedSample {

  @Test(groups = "issue1195-b")
  public void leftOut() {}

  @Factory
  public Object[] instances() {
    return new Object[] {new MixedMadeSample()};
  }
}
