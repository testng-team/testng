package org.testng.listeners.samples.issue1195;

import org.testng.annotations.Factory;
import org.testng.annotations.Listeners;
import org.testng.listeners.issue1195.InterceptorOfFactoryClass;

/** A factory class without a test method. Its listener has to stay in the run. */
@Listeners(InterceptorOfFactoryClass.class)
public class FactorySample {

  @Factory
  public Object[] instances() {
    return new Object[] {new FactoryMadeSample()};
  }
}
