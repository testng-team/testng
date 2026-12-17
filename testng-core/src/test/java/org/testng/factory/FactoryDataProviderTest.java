package org.testng.factory;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.TestNGException;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.factory.samples.BaseFactorySample;
import org.testng.factory.samples.FactoryDataProviderNotStaticSample;
import org.testng.factory.samples.FactoryDataProviderSample;
import org.testng.factory.samples.FactoryDataProviderStaticErrorSample;
import org.testng.factory.samples.FactoryDataProviderStaticSample;
import org.testng.factory.samples.FactoryDataProviderWithNoArgCtorErrorSample;
import org.testng.factory.samples.InheritedFactoryDataProviderSample;
import test.SimpleBaseTest;

public class FactoryDataProviderTest extends SimpleBaseTest {

  @Test(description = "Test @Factory(dataProvider) on a local static data provider")
  public void factoryWithLocalDataProvider() {
    runTest(FactoryDataProviderSample.class, 41, 42);
  }

  @Test(description = "Test @Factory(dataProvider) on a data provider in another class (static)")
  public void factoryWithStaticDataProvider() {
    runTest(FactoryDataProviderStaticSample.class, 43, 44);
  }

  @Test(
      description = "Test @Factory(dataProvider) on a data provider in another class (not static)")
  public void factoryWithNotStaticDataProvider() {
    runTest(FactoryDataProviderNotStaticSample.class, 43, 44);
  }

  @Test(description = "Test @Factory(dataProvider) on a non static data provider with no arg ctor")
  public void factoryWithNonStaticDataProvider() {
    runTest(FactoryDataProviderWithNoArgCtorErrorSample.class, 45, 46);
  }

  @Test(
      expectedExceptions = TestNGException.class,
      description = "Should fail because the data provider is not static")
  public void factoryWithNonStaticDataProviderShouldFail() {
    runTest(FactoryDataProviderStaticErrorSample.class, 43, 44);
  }

  @DataProvider
  public Object[][] externalProviderFactories() {
    return new Object[][] {
      {InheritedFactoryDataProviderSample.Child.class},
      {InheritedFactoryDataProviderSample.InstanceChild.class},
      {InheritedFactoryDataProviderSample.AbstractProviderChild.class},
      {InheritedFactoryDataProviderSample.ConcreteFactory.class}
    };
  }

  @Test(description = "GITHUB-3247", dataProvider = "externalProviderFactories")
  public void inheritedFactoryWithExternalDataProvider(Class<?> factoryClass) {
    runTest(factoryClass, 43, 44);
  }

  @Test(description = "GITHUB-3247")
  public void inheritedFactoryWithLocalProviderInAncestor() {
    runTest(InheritedFactoryDataProviderSample.LocalProviderChild.class, 43, 44);
  }

  private static void runTest(Class<?> cls, int n1, int n2) {
    TestNG tng = create(cls);
    TestListenerAdapter tla = new TestListenerAdapter();
    tng.addListener(tla);
    tng.run();

    assertThat(tla.getPassedTests())
        .describedAs("arguments of passed tests: getPassedTests()")
        .extracting(x -> ((BaseFactorySample) x.getInstance()).getN())
        .isEqualTo(Arrays.asList(n1, n2));
  }
}
