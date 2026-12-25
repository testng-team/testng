package org.testng.listeners.samples.issue1195.inherited;

import org.testng.annotations.Listeners;
import org.testng.annotations.Test;
import org.testng.listeners.issue1195.InterceptorOfMixedClass;
import org.testng.listeners.samples.issue1195.factory.MixedListenerFactory;

/**
 * A class that inherits the {@code @Factory} of its base, and carries a test method that the run
 * leaves out. The factory it owns produces the tests of the run, so its listener stays, and the
 * listener factory that its annotation declares stays the factory of the run.
 */
@Listeners({InterceptorOfMixedClass.class, MixedListenerFactory.class})
public class InheritedFactoryChild extends InheritedFactoryBase {

  @Test(groups = "issue1195-b")
  public void leftOut() {}
}
