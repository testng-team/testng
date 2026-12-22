package org.testng.internal.reflect;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/** Tells which values Java can pass to a parameter of a given type. */
public final class TypeAssignability {

  /**
   * The boxed types that fit each primitive type: its own boxed type, then the ones that reach it
   * by a widening primitive conversion (JLS 5.1.2). There is a key for each primitive type.
   */
  private static final Map<Class<?>, Set<Class<?>>> BOXED_TYPES_BY_PRIMITIVE =
      Map.of(
          boolean.class,
          Set.of(Boolean.class),
          byte.class,
          Set.of(Byte.class),
          char.class,
          Set.of(Character.class),
          short.class,
          Set.of(Short.class, Byte.class),
          int.class,
          Set.of(Integer.class, Short.class, Character.class, Byte.class),
          long.class,
          Set.of(Long.class, Integer.class, Short.class, Character.class, Byte.class),
          float.class,
          Set.of(Float.class, Long.class, Integer.class, Short.class, Character.class, Byte.class),
          double.class,
          Set.of(
              Double.class,
              Float.class,
              Long.class,
              Integer.class,
              Short.class,
              Character.class,
              Byte.class),
          void.class,
          Set.of());

  private TypeAssignability() {}

  /**
   * Checks whether a value can be passed to a parameter of the given type. For a primitive type,
   * its boxed type fits, and so do the boxed types that widen to it.
   *
   * @param type the parameter type.
   * @param value the value. {@code null} fits each type that is not primitive.
   * @return {@code true} when the value fits.
   */
  public static boolean isInstanceOf(Class<?> type, @Nullable Object value) {
    if (value == null) {
      return !type.isPrimitive();
    }
    if (type.isPrimitive()) {
      return Objects.requireNonNull(BOXED_TYPES_BY_PRIMITIVE.get(type)).contains(value.getClass());
    }
    return type.isInstance(value);
  }
}
