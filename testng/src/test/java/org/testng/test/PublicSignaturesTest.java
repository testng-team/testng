package org.testng.test;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarFile;
import java.util.stream.Stream;
import org.testng.TestNG;
import org.testng.annotations.Test;

/**
 * GITHUB-4028. The public API of the published jar uses some internal types. TestNG 9.0 removes
 * these uses. Until then, this test stops a new one.
 */
public class PublicSignaturesTest {

  /**
   * Each line is a public type, then an internal type that its signatures use, both without {@code
   * org.testng}. Remove a line when the use is gone. Do not add one: a caller would depend on the
   * internal type.
   */
  private static final List<String> KNOWN_USES =
      List.of(
          "ClassMethodMap -> internal.XmlMethodSelector",
          "DataProviderHolder -> internal.IConfiguration",
          "ISuite -> internal.annotations.IAnnotationFinder",
          "ITestNGMethod -> internal.ConstructorOrMethod",
          "SuiteRunner -> internal.IConfiguration",
          "SuiteRunner -> internal.annotations.IAnnotationFinder",
          "SuiteRunnerWorker -> internal.invokers.SuiteRunnerMap",
          "TestListenerAdapter -> internal.IResultListener2",
          "TestNG -> internal.IConfiguration",
          "TestRunner -> internal.IConfigEavesdropper",
          "TestRunner -> internal.IConfiguration",
          "TestRunner -> internal.annotations.IAnnotationFinder",
          "TestRunner -> internal.invokers.IInvoker",
          "TestRunner -> internal.result.ITestResultNotifier",
          "annotations.IFactoryAnnotation -> internal.annotations.IDataProvidable",
          "annotations.ITestAnnotation -> internal.annotations.IDataProvidable",
          "reporters.AbstractXmlReporter -> internal.reporters.ParameterSnapshotReader",
          "reporters.EmailableReporter2 -> internal.reporters.ParameterSnapshotReader",
          "reporters.ExitCodeListener -> internal.IResultListener2",
          "reporters.IReporterConfig -> internal.ReporterConfig$Property",
          "reporters.JUnitXMLReporter -> internal.IResultListener2",
          "reporters.jq.Main -> internal.reporters.ParameterSnapshotReader");

  @Test
  public void noOtherSignatureUsesAnInternalType() throws Exception {
    Set<String> uses = new TreeSet<>();
    // A signature of the published jar also uses Guice, which is optional.
    try (URLClassLoader withGuice =
        new URLClassLoader(urls(), ClassLoader.getPlatformClassLoader())) {
      for (Class<?> type : publicTypes(withGuice)) {
        signatureTypes(type)
            .filter(used -> isInternal(used.getName()))
            .forEach(used -> uses.add(shortName(type) + " -> " + shortName(used)));
      }
    }

    assertThat(uses).containsExactlyInAnyOrderElementsOf(KNOWN_USES);
  }

  private static URL[] urls() throws Exception {
    List<Path> jars = new ArrayList<>(ConsumerModules.jars("testng.modulePath"));
    jars.addAll(ConsumerModules.jars("testng.guicePath"));
    List<URL> urls = new ArrayList<>();
    for (Path jar : jars) {
      urls.add(jar.toUri().toURL());
    }
    return urls.toArray(new URL[0]);
  }

  private static List<Class<?>> publicTypes(ClassLoader loader) throws Exception {
    Class<?> testng = loader.loadClass(TestNG.class.getName());
    URL jar = testng.getProtectionDomain().getCodeSource().getLocation();
    List<Class<?>> types = new ArrayList<>();
    try (JarFile file = new JarFile(Path.of(jar.toURI()).toFile())) {
      List<String> names =
          file.stream()
              .map(Object::toString)
              .filter(name -> name.startsWith("org/testng/") && name.endsWith(".class"))
              .filter(name -> !name.endsWith("/package-info.class"))
              .map(name -> name.substring(0, name.length() - ".class".length()).replace('/', '.'))
              .filter(name -> !isInternal(name))
              .toList();
      for (String name : names) {
        Class<?> type = Class.forName(name, false, loader);
        if (isVisible(type)) {
          types.add(type);
        }
      }
    }
    assertThat(types).as("the public types of %s", jar).contains(testng);
    return types;
  }

  /** A nested type is visible only when the types around it are visible too. */
  private static boolean isVisible(Class<?> type) {
    for (Class<?> each = type; each != null; each = each.getEnclosingClass()) {
      if (!isVisible(each.getModifiers())) {
        return false;
      }
    }
    return true;
  }

  private static boolean isVisible(int modifiers) {
    return Modifier.isPublic(modifiers) || Modifier.isProtected(modifiers);
  }

  private static String shortName(Class<?> type) {
    return type.getName().substring("org.testng.".length());
  }

  private static boolean isInternal(String className) {
    return className.startsWith("org.testng.") && className.contains(".internal.");
  }

  /** The supertypes, and the types of the public and protected members of {@code type}. */
  private static Stream<Class<?>> signatureTypes(Class<?> type) {
    List<Type> types = new ArrayList<>(List.of(type.getGenericInterfaces()));
    if (type.getGenericSuperclass() != null) {
      types.add(type.getGenericSuperclass());
    }
    addBounds(types, type.getTypeParameters());
    for (Field field : type.getDeclaredFields()) {
      if (isVisible(field.getModifiers())) {
        types.add(field.getGenericType());
      }
    }
    Stream.<Executable>concat(
            Stream.of(type.getDeclaredConstructors()), Stream.of(type.getDeclaredMethods()))
        .filter(member -> isVisible(member.getModifiers()) && !member.isSynthetic())
        .forEach(
            member -> {
              types.add(member.getAnnotatedReturnType().getType());
              types.addAll(List.of(member.getGenericParameterTypes()));
              types.addAll(List.of(member.getGenericExceptionTypes()));
              addBounds(types, member.getTypeParameters());
            });
    return types.stream().flatMap(PublicSignaturesTest::classesIn);
  }

  private static void addBounds(List<Type> types, TypeVariable<?>[] variables) {
    for (TypeVariable<?> variable : variables) {
      types.addAll(List.of(variable.getBounds()));
    }
  }

  private static Stream<Class<?>> classesIn(Type type) {
    if (type instanceof Class) {
      Class<?> plain = (Class<?>) type;
      return plain.isArray() ? classesIn(plain.getComponentType()) : Stream.of(plain);
    }
    if (type instanceof ParameterizedType) {
      ParameterizedType generic = (ParameterizedType) type;
      return Stream.concat(
          classesIn(generic.getRawType()), classesIn(generic.getActualTypeArguments()));
    }
    if (type instanceof GenericArrayType) {
      return classesIn(((GenericArrayType) type).getGenericComponentType());
    }
    if (type instanceof WildcardType) {
      WildcardType wildcard = (WildcardType) type;
      return Stream.concat(
          classesIn(wildcard.getUpperBounds()), classesIn(wildcard.getLowerBounds()));
    }
    // The declaration of a type variable gives its bounds.
    return Stream.empty();
  }

  private static Stream<Class<?>> classesIn(Type[] types) {
    return Stream.of(types).flatMap(PublicSignaturesTest::classesIn);
  }
}
