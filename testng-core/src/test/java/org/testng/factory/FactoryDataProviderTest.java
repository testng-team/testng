package org.testng.factory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.testng.IDataProviderListener;
import org.testng.IDataProviderMethod;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.ITestObjectFactory;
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
import org.testng.factory.samples.NotStaticDataProvider;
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

  @Test(description = "GITHUB-3247")
  public void inheritedFactoryWithExternalInstanceProvider() {
    List<Object> createdProviders = new ArrayList<>();
    List<Object> receivers = new ArrayList<>();
    TestNG tng = create(InheritedFactoryDataProviderSample.InstanceChild.class);
    tng.setObjectFactory(
        new ITestObjectFactory() {
          @Override
          public <T> T newInstance(Class<T> cls, Object... parameters) {
            T instance = ITestObjectFactory.super.newInstance(cls, parameters);
            if (cls == NotStaticDataProvider.class) {
              createdProviders.add(instance);
            }
            return instance;
          }
        });
    tng.addListener(
        new IDataProviderListener() {
          @Override
          public void afterDataProviderExecution(
              IDataProviderMethod provider, ITestNGMethod method, ITestContext context) {
            receivers.add(provider.getInstance());
          }
        });
    runTest(tng, 43, 44);
    assertThat(createdProviders).hasSize(1);
    assertThat(createdProviders.get(0)).isExactlyInstanceOf(NotStaticDataProvider.class);
    assertThat(receivers).hasSize(1);
    assertThat(receivers.get(0)).isSameAs(createdProviders.get(0));
  }

  @Test(description = "GITHUB-3247")
  public void inheritedFactoryWithUnrelatedAbstractInstanceProvider() {
    assertThatThrownBy(
            () ->
                create(InheritedFactoryDataProviderSample.UnrelatedAbstractProviderChild.class)
                    .run())
        .isExactlyInstanceOf(TestNGException.class)
        .hasMessage(
            "\nCannot instantiate class "
                + InheritedFactoryDataProviderSample.UnrelatedAbstractProvider.class.getName())
        .hasCauseExactlyInstanceOf(InstantiationException.class);
  }

  private static void runTest(Class<?> cls, int n1, int n2) {
    runTest(create(cls), n1, n2);
  }

  private static void runTest(TestNG tng, int n1, int n2) {
    TestListenerAdapter tla = new TestListenerAdapter();
    tng.addListener(tla);
    tng.run();

    assertThat(tla.getPassedTests())
        .describedAs("arguments of passed tests: getPassedTests()")
        .extracting(x -> ((BaseFactorySample) x.getInstance()).getN())
        .isEqualTo(Arrays.asList(n1, n2));
  }
}
