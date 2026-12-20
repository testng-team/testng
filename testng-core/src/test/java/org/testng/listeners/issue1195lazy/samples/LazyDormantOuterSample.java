package org.testng.listeners.issue1195lazy.samples;

import org.testng.IInstanceInfo;
import org.testng.annotations.Factory;
import org.testng.annotations.Listeners;
import org.testng.annotations.Test;
import org.testng.internal.InstanceInfo;
import org.testng.listeners.issue1195.InterceptorOfMixedClass;

/**
 * The shape of {@link LazyInfoOuterSample}, whose whole chain contributes no test of the run:
 * the test of the class and the test that the lazy factory of its product creates sit in the
 * group that the run leaves out.
 */
@Listeners(InterceptorOfMixedClass.class)
public class LazyDormantOuterSample {

  @Test(groups = "issue1195-b")
  public void leftOut() {}

  @Factory
  public IInstanceInfo[] instances() {
    return new IInstanceInfo[] {
      new InstanceInfo<>(LazyDormantMiddleSample.class, new LazyDormantMiddleSample())
    };
  }
}

