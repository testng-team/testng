package org.testng.internal.annotations;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.testng.IAnnotationTransformer;
import org.testng.annotations.ITestAnnotation;
import org.testng.annotations.Test;

/** The annotation cache keeps one transformed entry per class or method, not per name. */
public class JDK15AnnotationFinderTest {

  /** Writes the class it was handed into the annotation, so a shared entry shows the wrong one. */
  static final class StampingTransformer implements IAnnotationTransformer {

    // Stamps, not classes: AssertJ cannot print an isolated nested class when an assertion fails.
    final List<String> transformed = new ArrayList<>();

    @Override
    public void transform(
        ITestAnnotation annotation,
        @Nullable Class testClass,
        @Nullable Constructor testConstructor,
        @Nullable Method testMethod) {
      Class<?> owner =
          testClass != null
              ? testClass
              : Objects.requireNonNull(testMethod, "a class or a method").getDeclaringClass();
      transformed.add(stamp(owner));
      annotation.setDescription(stamp(owner));
    }
  }

  static String stamp(Class<?> cls) {
    return cls.getName() + "@" + System.identityHashCode(cls);
  }

  @Test(description = "GITHUB-2730")
  public void sameNamedClassesFromDifferentClassLoadersKeepTheirOwnClassLevelTest() {
    StampingTransformer transformer = new StampingTransformer();
    JDK15AnnotationFinder finder = new JDK15AnnotationFinder(transformer);
    Class<?> first = new IsolatedLoader().loadIsolated(IsolatedClassLevelSample.class);
    Class<?> second = new IsolatedLoader().loadIsolated(IsolatedClassLevelSample.class);
    assertThat(first != second).isTrue();
    assertThat(first.getName()).isEqualTo(second.getName());

    ITestAnnotation firstAnnotation = finder.findAnnotation(first, ITestAnnotation.class);
    ITestAnnotation secondAnnotation = finder.findAnnotation(second, ITestAnnotation.class);

    assertThat(transformer.transformed).containsExactly(stamp(first), stamp(second));
    assertThat(firstAnnotation).isNotNull().isNotSameAs(secondAnnotation);
    assertThat(Objects.requireNonNull(firstAnnotation).getDescription()).isEqualTo(stamp(first));
    assertThat(Objects.requireNonNull(secondAnnotation).getDescription()).isEqualTo(stamp(second));
  }

  @Test(description = "GITHUB-2730")
  public void sameNamedMethodsFromDifferentClassLoadersKeepTheirOwnTest() throws Exception {
    StampingTransformer transformer = new StampingTransformer();
    JDK15AnnotationFinder finder = new JDK15AnnotationFinder(transformer);
    Class<?> first = new IsolatedLoader().loadIsolated(IsolatedSample.class);
    Class<?> second = new IsolatedLoader().loadIsolated(IsolatedSample.class);

    ITestAnnotation firstAnnotation =
        finder.findAnnotation(first.getDeclaredMethod("aTest"), ITestAnnotation.class);
    ITestAnnotation secondAnnotation =
        finder.findAnnotation(second.getDeclaredMethod("aTest"), ITestAnnotation.class);

    assertThat(transformer.transformed).containsExactly(stamp(first), stamp(second));
    assertThat(firstAnnotation).isNotNull().isNotSameAs(secondAnnotation);
    assertThat(Objects.requireNonNull(firstAnnotation).getDescription()).isEqualTo(stamp(first));
    assertThat(Objects.requireNonNull(secondAnnotation).getDescription()).isEqualTo(stamp(second));
  }

  public static class IsolatedSample {

    @Test
    public void aTest() {}
  }

  @Test
  public static class IsolatedClassLevelSample {

    public void aTest() {}
  }

  /** Defines a fresh copy of a sample class per instance, under the same name (from #3796). */
  static final class IsolatedLoader extends ClassLoader {

    IsolatedLoader() {
      super(JDK15AnnotationFinderTest.class.getClassLoader());
    }

    Class<?> loadIsolated(Class<?> sample) {
      String name = sample.getName();
      String path = name.replace('.', '/') + ".class";
      try (InputStream in = Objects.requireNonNull(getParent().getResourceAsStream(path), path)) {
        byte[] bytes = in.readAllBytes();
        return defineClass(name, bytes, 0, bytes.length);
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }
  }
}
