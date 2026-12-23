package org.testng.factory.samples;

import org.testng.annotations.Factory;

public class InheritedFactoryDataProviderSample {

  public abstract static class Parent {
    @Factory(dataProvider = "dp", dataProviderClass = StaticDataProvider.class)
    public Object[] create(int n) {
      return new Object[] {new BaseFactorySample(n)};
    }
  }

  public static class Child extends Parent {}

  public abstract static class InstanceParent {
    @Factory(dataProvider = "dp", dataProviderClass = NotStaticDataProvider.class)
    public Object[] create(int n) {
      return new Object[] {new BaseFactorySample(n)};
    }
  }

  public static class InstanceChild extends InstanceParent {}

  public abstract static class AbstractProvider extends StaticDataProvider {}

  public abstract static class AbstractProviderParent {
    @Factory(dataProvider = "dp", dataProviderClass = AbstractProvider.class)
    public Object[] create(int n) {
      return new Object[] {new BaseFactorySample(n)};
    }
  }

  public static class AbstractProviderChild extends AbstractProviderParent {}

  public static class ConcreteFactory {
    @Factory(dataProvider = "dp", dataProviderClass = AbstractProvider.class)
    public Object[] create(int n) {
      return new Object[] {new BaseFactorySample(n)};
    }
  }

  public abstract static class UnrelatedAbstractProvider extends NotStaticDataProvider {}

  public abstract static class UnrelatedAbstractProviderParent {
    @Factory(dataProvider = "dp", dataProviderClass = UnrelatedAbstractProvider.class)
    public Object[] create(int n) {
      return new Object[] {new BaseFactorySample(n)};
    }
  }

  public static class UnrelatedAbstractProviderChild extends UnrelatedAbstractProviderParent {}

  public abstract static class AbstractLocalProvider extends NotStaticDataProvider {}

  public abstract static class LocalProviderParent extends AbstractLocalProvider {
    @Factory(dataProvider = "dp", dataProviderClass = AbstractLocalProvider.class)
    public Object[] create(int n) {
      return new Object[] {new BaseFactorySample(n)};
    }
  }

  public static class LocalProviderChild extends LocalProviderParent {}
}
