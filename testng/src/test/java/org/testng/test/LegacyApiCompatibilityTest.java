package org.testng.test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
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
    Method method = ConvertedTest.class.getMethod("toString");
    ConstructorOrMethod wrapped = LegacyApiConsumer.constructorOrMethod(method);
    assertThat(wrapped.getMethod()).isEqualTo(method);
    assertThat(wrapped.getConstructor()).isNull();
  }

  @Test(description = "GITHUB-3640")
  public void legacyConstructorOrMethodWrapsAConstructor() throws Exception {
    Constructor<?> constructor = ConvertedTest.class.getConstructor(String.class, int.class);
    ConstructorOrMethod wrapped = LegacyApiConsumer.constructorOrMethod(constructor);
    assertThat(wrapped.getConstructor()).isEqualTo(constructor);
    assertThat(wrapped.getMethod()).isNull();
  }

  @Test(description = "GITHUB-3615")
  public void legacyDataProviderCreatesInstancesAndSkipsFailedRows() {
    Object[] instances =
        LegacyApiConsumer.wrapDataProvider(
            ConvertedTest.class,
            Arrays.asList(
                new Object[] {"first", 1}, new Object[] {"broken", 2}, new Object[] {"last", 3}));
    assertThat(instances)
        .extracting("name", "number")
        .containsExactly(tuple("first", 1), tuple("last", 3));
    assertThat(LegacyApiConsumer.wrapDataProvider(ConvertedTest.class, Collections.emptyList()))
        .isEmpty();
  }

  public static class ConvertedTest {
    public final String name;
    public final int number;

    public ConvertedTest(String name, int number) {
      if ("broken".equals(name)) {
        throw new IllegalArgumentException("Cannot create this row");
      }
      this.name = name;
      this.number = number;
    }
  }
}
