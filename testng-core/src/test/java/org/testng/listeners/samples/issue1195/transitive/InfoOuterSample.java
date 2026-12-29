package org.testng.listeners.samples.issue1195.transitive;

import org.testng.IInstanceInfo;
import org.testng.annotations.Factory;
import org.testng.annotations.Listeners;
import org.testng.annotations.Test;
import org.testng.internal.InstanceInfo;
import org.testng.listeners.issue1195.InterceptorOfMixedClass;
import org.testng.listeners.samples.issue1195.factory.MixedListenerFactory;

/**
 * The shape of {@link DirectOuterSample}, with a {@code @Factory} that returns {@link
 * IInstanceInfo} in place of the instances. The wrapper carries the factory data of the result
 * slot, so the factory provenance of the class reaches the factory of its product the same way that
 * the direct return form carries it.
 */
@Listeners({InterceptorOfMixedClass.class, MixedListenerFactory.class})
public class InfoOuterSample {

  @Test(groups = "issue1195-b")
  public void leftOut() {}

  @Factory
  public IInstanceInfo[] instances() {
    return new IInstanceInfo[] {new InstanceInfo<>(InfoMiddleSample.class, new InfoMiddleSample())};
  }
}
