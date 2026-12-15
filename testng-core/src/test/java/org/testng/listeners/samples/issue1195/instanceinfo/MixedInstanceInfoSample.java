package org.testng.listeners.samples.issue1195.instanceinfo;

import org.testng.IInstanceInfo;
import org.testng.annotations.Factory;
import org.testng.annotations.Listeners;
import org.testng.annotations.Test;
import org.testng.internal.InstanceInfo;
import org.testng.listeners.issue1195.InterceptorOfMixedClass;
import org.testng.listeners.samples.issue1195.factory.MixedListenerFactory;
import org.testng.listeners.samples.issue1195.factory.MixedMadeSample;

/**
 * The shape of {@link org.testng.listeners.samples.issue1195.factory.MixedSample}, with a {@code
 * Factory} that returns {@link IInstanceInfo} in place of the instances. Producing the tests of the
 * run keeps the class in it: its listener stays, and the listener factory that its annotation
 * declares stays the factory of the run.
 */
@Listeners({InterceptorOfMixedClass.class, MixedListenerFactory.class})
public class MixedInstanceInfoSample {

  @Test(groups = "issue1195-b")
  public void leftOut() {}

  @Factory
  public IInstanceInfo[] instances() {
    return new IInstanceInfo[] {new InstanceInfo<>(MixedMadeSample.class, new MixedMadeSample())};
  }
}
