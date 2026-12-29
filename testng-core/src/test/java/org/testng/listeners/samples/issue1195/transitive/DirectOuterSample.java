package org.testng.listeners.samples.issue1195.transitive;

import org.testng.annotations.Factory;
import org.testng.annotations.Listeners;
import org.testng.annotations.Test;
import org.testng.listeners.issue1195.InterceptorOfMixedClass;
import org.testng.listeners.samples.issue1195.factory.MixedListenerFactory;

/**
 * A class that carries a test method the run leaves out, and a {@code @Factory} whose product
 * declares another {@code @Factory} that produces the test of the run. Producing the test of the
 * run keeps the class in it, although only a factory two steps below it runs it: its listener
 * stays, and the listener factory that its annotation declares stays the factory of the run.
 */
@Listeners({InterceptorOfMixedClass.class, MixedListenerFactory.class})
public class DirectOuterSample {

  @Test(groups = "issue1195-b")
  public void leftOut() {}

  @Factory
  public Object[] instances() {
    return new Object[] {new DirectMiddleSample()};
  }
}
