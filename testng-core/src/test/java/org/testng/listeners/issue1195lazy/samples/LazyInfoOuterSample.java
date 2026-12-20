package org.testng.listeners.issue1195lazy.samples;

import org.testng.IInstanceInfo;
import org.testng.annotations.Factory;
import org.testng.annotations.Listeners;
import org.testng.annotations.Test;
import org.testng.internal.InstanceInfo;
import org.testng.listeners.issue1195.InterceptorOfMixedClass;
import org.testng.listeners.samples.issue1195.factory.MixedListenerFactory;

/**
 * A transitive {@code IInstanceInfo} chain whose last hop instantiates lazily: the factory of
 * the class returns its product in the {@link IInstanceInfo} form, and the product declares a
 * lazy constructor {@code @Factory} that creates the instances whose test runs only when the
 * run needs them. The class keeps the run through the product of its own factory, although
 * the instances that run the test come from the factory of that product.
 */
@Listeners({InterceptorOfMixedClass.class, MixedListenerFactory.class})
public class LazyInfoOuterSample {

  @Test(groups = "issue1195-b")
  public void leftOut() {}

  @Factory
  public IInstanceInfo[] instances() {
    return new IInstanceInfo[] {
      new InstanceInfo<>(LazyInfoMiddleSample.class, new LazyInfoMiddleSample())
    };
  }
}

