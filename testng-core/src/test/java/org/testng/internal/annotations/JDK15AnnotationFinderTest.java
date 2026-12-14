package org.testng.internal.annotations;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.testng.ITestObjectFactory;
import org.testng.annotations.IConfigurationAnnotation;
import org.testng.annotations.ITestAnnotation;
import org.testng.annotations.Test;
import org.testng.internal.ConfigurationMethod;
import org.testng.internal.ConstructorOrMethod;
import org.testng.internal.IObject;
import org.testng.internal.TestNGMethod;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

/**
 * The reads that decide a run hand the running class to the annotation transformers without
 * breaking the public contract of {@link org.testng.IAnnotationTransformer}: exactly one of the
 * class, the constructor and the method names the place the annotation was read from.
 */
public class JDK15AnnotationFinderTest {

  /** Records every {@code @Test} transform call that carries a method. */
  static final class RecordingTransformer implements IAnnotationTransformer {

    final List<TestCall> testCalls = new ArrayList<>();
    final List<ConfigurationCall> configurationCalls = new ArrayList<>();

    @Override
    public void transform(
        ITestAnnotation annotation,
        @Nullable Class testClass,
        @Nullable Constructor testConstructor,
        @Nullable Method testMethod,
        @Nullable Class<?> occurringClazz) {
      if (testMethod != null) {
        testCalls.add(new TestCall(testClass, testConstructor, testMethod, occurringClazz));
      }
    }

    @Override
    public void transform(
        IConfigurationAnnotation annotation,
        @Nullable Class testClass,
        @Nullable Constructor testConstructor,
        @Nullable Method testMethod) {
      if (testMethod != null) {
        configurationCalls.add(new ConfigurationCall(testClass, testConstructor, testMethod));
      }
    }
  }

  /** One recorded {@code @Test} transform call that carried a method. */
  static final class TestCall {
    final @Nullable Class<?> testClass;
    final @Nullable Constructor<?> testConstructor;
    final Method testMethod;
    final @Nullable Class<?> occurring;

    TestCall(
        @Nullable Class<?> testClass,
        @Nullable Constructor<?> testConstructor,
        Method testMethod,
        @Nullable Class<?> occurring) {
      this.testClass = testClass;
      this.testConstructor = testConstructor;
      this.testMethod = testMethod;
      this.occurring = occurring;
    }

    @Nullable
    Class<?> testClass() {
      return testClass;
    }

    @Nullable
    Class<?> occurring() {
      return occurring;
    }
  }

  /** One recorded configuration transform call that carried a method. */
  static final class ConfigurationCall {
    final @Nullable Class<?> testClass;
    final @Nullable Constructor<?> testConstructor;
    final Method testMethod;

    ConfigurationCall(
        @Nullable Class<?> testClass, @Nullable Constructor<?> testConstructor, Method testMethod) {
      this.testClass = testClass;
      this.testConstructor = testConstructor;
      this.testMethod = testMethod;
    }
  }

  @Test(description = "GITHUB-2868")
  public void aClassLevelTestHandsTheTransformerTheMethodAsItsOnlyLocation() throws Exception {
    RecordingTransformer transformer = new RecordingTransformer();
    JDK15AnnotationFinder finder = new JDK15AnnotationFinder(transformer);
    Method selected = ClassLevelSample.class.getDeclaredMethod("selected");
    TestNGMethod method =
        new TestNGMethod(
            new ITestObjectFactory() {},
            selected,
            finder,
            new XmlTest(new XmlSuite()),
            new IObject.IdentifiableObject(new ClassLevelSample()));

    assertThat(AnnotationHelper.findTest(finder, method)).isNotNull();

    // The method is the only location the transformer receives: the class-level @Test selects
    // the method, but the class travels as the internal context alone.
    assertThat(transformer.testCalls).hasSize(1);
    TestCall call = transformer.testCalls.get(0);
    assertThat(call.testClass).as("no class location next to a method location").isNull();
    assertThat(call.testConstructor).isNull();
    assertThat(call.testMethod).isEqualTo(selected);
    assertThat(call.occurring).isEqualTo(ClassLevelSample.class);
  }

  @Test(description = "GITHUB-2868")
  public void sameNamedClassesFromDifferentClassLoadersDoNotShareATransformedEntry()
      throws Exception {
    RecordingTransformer transformer = new RecordingTransformer();
    JDK15AnnotationFinder finder = new JDK15AnnotationFinder(transformer);
    Class<?> first = new IsolatedLoader().loadIsolated();
    Class<?> second = new IsolatedLoader().loadIsolated();
    assertThat(first).isNotSameAs(second);
    assertThat(first.getName()).isEqualTo(second.getName());

    Method one = first.getDeclaredMethod("aTest");
    Method two = second.getDeclaredMethod("aTest");
    ITestAnnotation firstAnnotation = finder.findAnnotation(first, one, ITestAnnotation.class);
    ITestAnnotation secondAnnotation = finder.findAnnotation(second, two, ITestAnnotation.class);

    // Each class keeps its own transformed entry: the transformer answers once per class
    // identity, with the class it was handed.
    assertThat(transformer.testCalls).hasSize(2);
    assertThat(transformer.testCalls.get(0).occurring).isSameAs(first);
    assertThat(transformer.testCalls.get(1).occurring).isSameAs(second);
    assertThat(firstAnnotation).isNotSameAs(secondAnnotation);
  }

  @Test(description = "GITHUB-2868")
  public void anInheritedConfigurationMethodSharesOneTransformedEntry() throws Exception {
    RecordingTransformer transformer = new RecordingTransformer();
    JDK15AnnotationFinder finder = new JDK15AnnotationFinder(transformer);
    Method setup = ConfigParent.class.getDeclaredMethod("setup");

    newConfigurationMethod(finder, setup, new ConfigChild());
    newConfigurationMethod(finder, setup, new ConfigParent());

    // Both bindings read the same annotation, so the transformer answers once for the inherited
    // configuration method, as it did before the lookup learned the running class.
    assertThat(transformer.configurationCalls).hasSize(1);
  }

  private static void newConfigurationMethod(
      JDK15AnnotationFinder finder, Method setup, Object instance) {
    new ConfigurationMethod(
        new ITestObjectFactory() {},
        new ConstructorOrMethod(setup),
        finder,
        false,
        false,
        false,
        false,
        false,
        false,
        true,
        false,
        false,
        new String[0],
        new String[0],
        new XmlTest(new XmlSuite()),
        new IObject.IdentifiableObject(instance));
  }

  /** An unannotated public method that the class-level {@code @Test} selects. */
  @Test
  public static class ClassLevelSample {

    public void selected() {}
  }

  public static class IsolatedSample {

    @Test
    public void aTest() {}
  }

  public static class ConfigParent {

    @org.testng.annotations.BeforeMethod
    public void setup() {}
  }

  public static class ConfigChild extends ConfigParent {}

  /** Defines one fresh copy of {@link IsolatedSample} per instance, under the same name. */
  static final class IsolatedLoader extends ClassLoader {

    IsolatedLoader() {
      super(JDK15AnnotationFinderTest.class.getClassLoader());
    }

    Class<?> loadIsolated() {
      String name = IsolatedSample.class.getName();
      String path = name.replace('.', '/') + ".class";
      try (InputStream in = getParent().getResourceAsStream(path)) {
        byte[] bytes = in.readAllBytes();
        return defineClass(name, bytes, 0, bytes.length);
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }
  }
}
