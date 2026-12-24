package org.testng.test;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import org.testng.annotations.IFactoryAnnotation;
import org.testng.annotations.ITestOrConfiguration;
import org.testng.annotations.Lazy;
import org.testng.annotations.Test;
import org.testng.compatibility.LegacyApiConsumer;
import org.testng.internal.ConstructorOrMethod;
import org.testng.internal.annotations.FactoryAnnotation;
import org.testng.internal.annotations.TestOrConfiguration;

/**
 * Runs consumers compiled against the {@code apiBaselineVersion} release with the current merged
 * jar.
 */
public class LegacyApiCompatibilityTest {

  @Test(description = "GITHUB-3615")
  public void legacyConfigurationKeepsTheDefaultPriority() {
    ITestOrConfiguration annotation = LegacyApiConsumer.configuration();
    assertThat(annotation.getPriority()).isZero();
    annotation.setPriority(-5);
    assertThat(annotation.getPriority()).isZero();
  }

  @Test(description = "GITHUB-3615")
  public void legacyFactoryLeavesLazyInstantiationUnset() {
    IFactoryAnnotation annotation = LegacyApiConsumer.factory();
    assertThat(annotation.getLazy()).isEqualTo(Lazy.UNSET);
    annotation.setLazy(Lazy.TRUE);
    annotation.setLazy(null);
    assertThat(annotation.getLazy()).isEqualTo(Lazy.UNSET);
  }

  @Test(description = "GITHUB-3615")
  public void currentAnnotationsStillStoreTheNewSettings() {
    ITestOrConfiguration configuration = new TestOrConfiguration();
    configuration.setPriority(-5);
    assertThat(configuration.getPriority()).isEqualTo(-5);

    IFactoryAnnotation factory = new FactoryAnnotation();
    factory.setLazy(Lazy.TRUE);
    assertThat(factory.getLazy()).isEqualTo(Lazy.TRUE);
    factory.setLazy(null);
    assertThat(factory.getLazy()).isEqualTo(Lazy.UNSET);
  }

  @Test(description = "GITHUB-3640")
  public void legacyConstructorOrMethodWrapsAMethod() throws Exception {
    Method method = SampleWithConstructor.class.getMethod("toString");
    ConstructorOrMethod wrapped = LegacyApiConsumer.constructorOrMethod(method);
    assertThat(wrapped.getMethod()).isEqualTo(method);
    assertThat(wrapped.getConstructor()).isNull();
  }

  @Test(description = "GITHUB-3640")
  public void legacyConstructorOrMethodWrapsAConstructor() throws Exception {
    Constructor<?> constructor =
        SampleWithConstructor.class.getConstructor(String.class, int.class);
    ConstructorOrMethod wrapped = LegacyApiConsumer.constructorOrMethod(constructor);
    assertThat(wrapped.getConstructor()).isEqualTo(constructor);
    assertThat(wrapped.getMethod()).isNull();
  }

  public static class SampleWithConstructor {
    public SampleWithConstructor(String name, int number) {}
  }
}
