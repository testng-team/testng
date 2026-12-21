package org.testng.factory.samples.issue3111;

import org.testng.IInstanceInfo;
import org.testng.annotations.Factory;
import org.testng.annotations.Test;
import org.testng.internal.InstanceInfo;

public class InstanceInfoFactorySample {

  private final int i;

  public InstanceInfoFactorySample(int i) {
    this.i = i;
  }

  public InstanceInfoFactorySample() {
    this(0);
  }

  public int getI() {
    return i;
  }

  @Test
  public void test() {}

  @Factory
  public IInstanceInfo<?>[] data() {
    return new IInstanceInfo<?>[] {
      new InstanceInfo<>(InstanceInfoFactorySample.class, new InstanceInfoFactorySample(1)),
      new InstanceInfo<>(InstanceInfoFactorySample.class, new InstanceInfoFactorySample(2)),
    };
  }
}
