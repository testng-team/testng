package org.testng.test;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.testng.IConstructorOrMethod;
import org.testng.ITestNGListener;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.Reporter;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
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

  @Test(description = "GITHUB-4028")
  public void legacyCodeReadsAMethod() throws Exception {
    Method method = SampleWithConstructor.class.getMethod("equals", Object.class);
    assertThat(LegacyApiConsumer.describe(LegacyApiConsumer.constructorOrMethod(method)))
        .containsExactly(method, null, "equals", Object.class, List.of(Object.class));
  }

  @Test(description = "GITHUB-4028")
  public void legacyCodeReadsAConstructor() throws Exception {
    Constructor<?> constructor =
        SampleWithConstructor.class.getConstructor(String.class, int.class);
    assertThat(LegacyApiConsumer.describe(LegacyApiConsumer.constructorOrMethod(constructor)))
        .containsExactly(
            null,
            constructor,
            SampleWithConstructor.class.getName(),
            SampleWithConstructor.class,
            List.of(String.class, int.class));
  }

  @Test(description = "GITHUB-4028")
  public void aLegacyListenerReadsTheMethodOfARun() throws Exception {
    LegacyApiConsumer.LegacyListener listener = new LegacyApiConsumer.LegacyListener();
    TestNG testng = new TestNG(false);
    testng.setVerbose(0);
    testng.setTestClasses(new Class<?>[] {SampleWithTest.class});
    testng.addListener(listener);

    testng.run();

    assertThat(testng.getStatus()).isZero();
    assertThat(listener.members)
        .containsExactly(
            Arrays.asList(
                SampleWithTest.class.getMethod("test"),
                null,
                "test",
                SampleWithTest.class,
                List.of()));
  }

  @Test(description = "GITHUB-4028. The accessors do not call a method that a subclass can have")
  public void aLegacySubclassWithItsOwnGetExecutableKeepsTheAccessors() throws Exception {
    Method method = SampleWithConstructor.class.getMethod("hashCode");
    ConstructorOrMethod member = new LegacyApiConsumer.LegacyMember(method);
    assertThat(LegacyApiConsumer.describe(member))
        .containsExactly(method, null, "hashCode", Object.class, List.of());
  }

  @Test(description = "GITHUB-4028")
  public void theClassStillDeclaresTheLegacyAccessors() {
    assertThat(ConstructorOrMethod.class.getDeclaredMethods())
        .extracting(Method::getName)
        .contains(
            "getMethod", "getConstructor", "getName", "getDeclaringClass", "getParameterTypes");
  }

  @Test(description = "GITHUB-4028")
  public void currentCodeCallsALegacyImplementationOfITestNGMethod() {
    ITestNGMethod testMethod =
        (ITestNGMethod)
            Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {LegacyApiConsumer.LegacyTestMethod.class},
                (proxy, method, arguments) ->
                    method.isDefault()
                        ? InvocationHandler.invokeDefault(proxy, method, arguments)
                        : SampleWithTest.class);

    IConstructorOrMethod member = testMethod.getConstructorOrMethod();

    assertThat(member.getExecutable()).isEqualTo(SampleWithTest.class.getMethods()[0]);
  }

  @Test(description = "GITHUB-4026")
  public void aLegacyRetryAnalyzerCastsTheResultOfARun() {
    TestListenerAdapter results = new TestListenerAdapter();

    run(FailsOnceSample.class, results);

    assertThat(results.getFailedTests()).isEmpty();
    assertThat(results.getSkippedTests()).hasSize(1);
    assertThat(results.getPassedTests()).hasSize(1);
  }

  @Test(description = "GITHUB-4026")
  public void aLegacyListenerCopiesTheAttributesOfARun() {
    Map<String, Object> copied = new HashMap<>();
    ITestResult copy =
        (ITestResult)
            Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {ITestResult.class},
                (proxy, method, arguments) -> {
                  assertThat(method.getName()).isEqualTo("setAttribute");
                  return copied.put((String) arguments[0], arguments[1]);
                });

    run(AttributeSample.class, new LegacyApiConsumer.LegacyResultCopier(copy));

    assertThat(copied).containsExactly(Map.entry("key", "value"));
  }

  @Test(description = "GITHUB-4026")
  public void legacyCodeCreatesObjects() throws Exception {
    Constructor<?> constructor =
        SampleWithConstructor.class.getConstructor(String.class, int.class);

    assertThat(LegacyApiConsumer.LegacyInstances.fromAMethodReference(SampleWithTest.class))
        .isInstanceOf(SampleWithTest.class);
    assertThat(
            List.of(
                LegacyApiConsumer.LegacyInstances.fromAClass(
                    SampleWithConstructor.class, "name", 1),
                LegacyApiConsumer.LegacyInstances.fromAName(
                    SampleWithConstructor.class.getName(), "name", 1),
                LegacyApiConsumer.LegacyInstances.fromAConstructor(constructor, "name", 1)))
        .hasOnlyElementsOfType(SampleWithConstructor.class);
  }

  private static void run(Class<?> sample, ITestNGListener listener) {
    TestNG testng = new TestNG(false);
    testng.setVerbose(0);
    testng.setTestClasses(new Class<?>[] {sample});
    testng.addListener(listener);
    testng.run();
  }

  public static class FailsOnceSample {
    private int calls;

    @Test(retryAnalyzer = LegacyApiConsumer.LegacyRetryAnalyzer.class)
    public void test() {
      assertThat(++calls).isEqualTo(2);
    }
  }

  public static class AttributeSample {
    @Test
    public void test() {
      Reporter.getCurrentTestResult().setAttribute("key", "value");
    }
  }

  public static class SampleWithTest {
    @Test
    public void test() {}
  }

  public static class SampleWithConstructor {
    public SampleWithConstructor(String name, int number) {}
  }
}
