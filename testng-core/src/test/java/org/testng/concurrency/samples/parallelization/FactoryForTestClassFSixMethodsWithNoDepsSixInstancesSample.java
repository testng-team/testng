package org.testng.concurrency.samples.parallelization;

import java.util.ArrayList;
import java.util.List;
import org.testng.TestNGException;
import org.testng.annotations.Factory;
import org.testng.internal.instance.InstanceCreator;

public class FactoryForTestClassFSixMethodsWithNoDepsSixInstancesSample {
  @Factory
  public Object[] init() {
    List<Object> instances = new ArrayList<>();

    try {
      instances.add(InstanceCreator.newInstance(TestClassFSixMethodsWithNoDepsSample.class));
      instances.add(InstanceCreator.newInstance(TestClassFSixMethodsWithNoDepsSample.class));
      instances.add(InstanceCreator.newInstance(TestClassFSixMethodsWithNoDepsSample.class));
      instances.add(InstanceCreator.newInstance(TestClassFSixMethodsWithNoDepsSample.class));
      instances.add(InstanceCreator.newInstance(TestClassFSixMethodsWithNoDepsSample.class));
      instances.add(InstanceCreator.newInstance(TestClassFSixMethodsWithNoDepsSample.class));
    } catch (TestNGException e) {
      throw new RuntimeException(
          "Could not instantiate an instance of TestClassFSixMethodsWithNoDepsSample", e);
    }

    return instances.toArray();
  }
}
