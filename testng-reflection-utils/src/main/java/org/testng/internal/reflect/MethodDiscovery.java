package org.testng.internal.reflect;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/** Finds the methods of a class, with the ones that it inherits. */
public final class MethodDiscovery {

  private MethodDiscovery() {}

  /**
   * Returns the same methods as {@link #getAvailableMethods(Class)}, without the default methods
   * that share their name with another method.
   *
   * @param clazz the class.
   * @return the methods.
   */
  public static Set<Method> getAvailableMethodsExcludingDefaults(Class<?> clazz) {
    // First group the methods based on names
    Map<String, List<Method>> groups =
        getAvailableMethods(clazz).stream().collect(Collectors.groupingBy(Method::getName));
    // Remove any methods that are default methods (which is usually true only with methods in
    // interfaces that are classified as "default" methods
    groups.values().stream()
        .filter(group -> group.size() > 1)
        .forEach(group -> group.removeIf(Method::isDefault));
    // Wrap them back into a set and return to the caller.
    return groups.values().stream().flatMap(Collection::stream).collect(Collectors.toSet());
  }

  /**
   * Per-class memo of {@link #getAvailableMethods(Class)}. Lives in a {@link ClassValue} so the
   * table is discarded with the class and never pins a class loader. Callers receive a defensive
   * copy; the cached set is never mutated.
   */
  private static final ClassValue<Set<Method>> AVAILABLE_METHODS =
      new ClassValue<>() {
        @Override
        protected Set<Method> computeValue(Class<?> type) {
          return Set.copyOf(computeAvailableMethods(type));
        }
      };

  /**
   * How many times {@link #computeAvailableMethods(Class)} has run. Tests use this as the
   * call-count regression for GITHUB-3437: a cache hit must not walk the hierarchy again.
   */
  static final AtomicInteger availableMethodsComputes = new AtomicInteger();

  /**
   * Returns the methods that the class declares, and the ones that it inherits by the access rules
   * of Java. It leaves out the methods of {@link Object}, and a {@code main} method that the class
   * itself declares, but not one that it inherits.
   *
   * @param clazz the class, or {@code null}.
   * @return the methods, in a set that the caller can change. It is empty for {@code null} and for
   *     {@link Object}.
   */
  public static Set<Method> getAvailableMethods(@Nullable Class<?> clazz) {
    if (clazz == null || clazz.equals(Object.class)) {
      return new HashSet<>();
    }
    return new HashSet<>(AVAILABLE_METHODS.get(clazz));
  }

  private static Set<Method> computeAvailableMethods(Class<?> clazz) {
    availableMethodsComputes.incrementAndGet();
    Map<String, Set<Method>> methods = new HashMap<>();
    for (final Method declaredMethod : ReflectionHelper.getLocalMethods(clazz)) {
      appendMethod(methods, declaredMethod);
    }

    Class<?> parent = clazz.getSuperclass();
    if (null != parent) {
      while (!Object.class.equals(parent)) {
        Set<Map.Entry<String, Set<Method>>> extractedMethods =
            extractMethods(clazz, parent, methods).entrySet();
        for (Map.Entry<String, Set<Method>> extractedMethod : extractedMethods) {
          Set<Method> m = methods.get(extractedMethod.getKey());
          if (m == null) {
            methods.put(extractedMethod.getKey(), extractedMethod.getValue());
          } else {
            m.addAll(extractedMethod.getValue());
          }
        }
        parent = parent.getSuperclass();
      }
    }

    Set<Method> returnValue = new HashSet<>();
    for (Set<Method> each : methods.values()) {
      returnValue.addAll(each);
    }
    return returnValue;
  }

  private static void appendMethod(Map<String, Set<Method>> methods, Method declaredMethod) {
    Set<Method> declaredMethods =
        methods.computeIfAbsent(declaredMethod.getName(), k -> new HashSet<>());
    declaredMethods.add(declaredMethod);
  }

  private static Map<String, Set<Method>> extractMethods(
      Class<?> childClass, Class<?> clazz, Map<String, Set<Method>> collected) {
    Map<String, Set<Method>> methods = new HashMap<>();

    Method[] declaredMethods = clazz.getDeclaredMethods();

    Package childPackage = childClass.getPackage();
    Package classPackage = clazz.getPackage();
    boolean isSamePackage = isSamePackage(childPackage, classPackage);

    for (Method method : declaredMethods) {
      if (canInclude(isSamePackage, method, collected)) {
        appendMethod(methods, method);
      }
    }

    return methods;
  }

  private static boolean canInclude(
      boolean isSamePackage, Method method, Map<String, Set<Method>> collected) {
    int methodModifiers = method.getModifiers();
    boolean visible =
        (Modifier.isPublic(methodModifiers) || Modifier.isProtected(methodModifiers))
            || (isSamePackage && !Modifier.isPrivate(methodModifiers));
    boolean hasNoInheritanceTraits =
        !isOverridden(method, collected) && !Modifier.isAbstract(methodModifiers);
    return visible && hasNoInheritanceTraits;
  }

  private static boolean isSamePackage(Package childPackage, Package classPackage) {
    boolean isSamePackage = false;

    if ((null == childPackage) && (null == classPackage)) {
      isSamePackage = true;
    }
    if ((null != childPackage) && (null != classPackage)) {
      isSamePackage = childPackage.getName().equals(classPackage.getName());
    }
    return isSamePackage;
  }

  private static boolean isOverridden(Method method, Map<String, Set<Method>> methodsByName) {
    Set<Method> collectedMethods = methodsByName.get(method.getName());
    if (collectedMethods == null) {
      return false;
    }
    Class<?> methodClass = method.getDeclaringClass();
    Class<?>[] methodParams = method.getParameterTypes();

    for (Method m : collectedMethods) {
      Class<?>[] paramTypes = m.getParameterTypes();
      if (methodClass.isAssignableFrom(m.getDeclaringClass())
          && methodParams.length == paramTypes.length) {
        boolean sameParameters = true;
        for (int i = 0; i < methodParams.length; i++) {
          if (!methodParams[i].equals(paramTypes[i])) {
            sameParameters = false;
            break;
          }
        }

        if (sameParameters) {
          return true;
        }
      }
    }

    return false;
  }
}
