package org.testng.listeners.samples.issue1195.nested;

import org.testng.IInstanceInfo;
import org.testng.annotations.Factory;
import org.testng.internal.InstanceInfo;

/**
 * A {@code @Factory} that returns its instance in the {@link IInstanceInfo} form, and whose product
 * itself declares another {@code @Factory}. Discovery has to run the factory of the product on the
 * instance that the wrapper holds, so the nested factory creates its own test product.
 */
public class NestedFactoryHolderSample {

  @Factory
  public IInstanceInfo[] instances() {
    return new IInstanceInfo[] {
      new InstanceInfo<>(NestedFactoryProductSample.class, new NestedFactoryProductSample())
    };
  }
}
