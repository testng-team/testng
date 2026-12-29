package org.testng.listeners.samples.issue1195.transitive;

import org.testng.IInstanceInfo;
import org.testng.annotations.Factory;
import org.testng.annotations.Listeners;
import org.testng.annotations.Test;
import org.testng.internal.InstanceInfo;
import org.testng.listeners.issue1195.InterceptorOfMixedClass;

/**
 * The shape of {@link InfoOuterSample}, whose whole factory chain contributes no test method of the
 * run: its own test and the test of the leaf sit in the group that the run leaves out. A chain that
 * contributes no selected test keeps no class in the run, so its listener stays out too.
 */
@Listeners(InterceptorOfMixedClass.class)
public class DormantOuterSample {

  @Test(groups = "issue1195-b")
  public void leftOut() {}

  @Factory
  public IInstanceInfo[] instances() {
    return new IInstanceInfo[] {
      new InstanceInfo<>(DormantMiddleSample.class, new DormantMiddleSample())
    };
  }
}
