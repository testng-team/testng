package org.testng.concurrency.samples.parallelization;

import java.util.ArrayList;
import java.util.List;
import org.testng.TestNGException;
import org.testng.annotations.Factory;
import org.testng.internal.instance.InstanceCreator;

public class FactoryForTestClassDThreeMethodsWithNoDepsFourInstancesSample {
  @Factory
  public Object[] init() {
    List<Object> instances = new ArrayList<>();

    try {
      instances.add(InstanceCreator.newInstance(TestClassDThreeMethodsWithNoDepsSample.class));
      instances.add(InstanceCreator.newInstance(TestClassDThreeMethodsWithNoDepsSample.class));
      instances.add(InstanceCreator.newInstance(TestClassDThreeMethodsWithNoDepsSample.class));
      instances.add(InstanceCreator.newInstance(TestClassDThreeMethodsWithNoDepsSample.class));
    } catch (TestNGException e) {
      throw new RuntimeException(
          "Could not instantiate an instance of TestClassDThreeMethodsWithNoDepsSample", e);
    }

    return instances.toArray();
  }
}
