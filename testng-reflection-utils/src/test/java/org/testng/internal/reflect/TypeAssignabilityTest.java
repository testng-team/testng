package org.testng.internal.reflect;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class TypeAssignabilityTest {

  private static final List<Object> BOXED_VALUES =
      List.of(true, (byte) 1, 'a', (short) 1, 1, 1L, 1f, 1d);

  /** One method for each primitive type that a parameter can have. */
  @SuppressWarnings("unused")
  private static final class Targets {
    static void accept(boolean value) {}

    static void accept(byte value) {}

    static void accept(char value) {}

    static void accept(short value) {}

    static void accept(int value) {}

    static void accept(long value) {}

    static void accept(float value) {}

    static void accept(double value) {}
  }

  private static List<Method> targets() {
    return Arrays.stream(Targets.class.getDeclaredMethods())
        .filter(method -> method.getName().equals("accept"))
        .toList();
  }

  @DataProvider
  public static Object[][] primitiveConversions() {
    List<Object[]> rows = new ArrayList<>();
    for (Method target : targets()) {
      for (Object value : BOXED_VALUES) {
        rows.add(new Object[] {target.getParameterTypes()[0], value, javaAccepts(target, value)});
      }
    }
    return rows.toArray(new Object[0][]);
  }

  /** Asks the JVM, so that the expectation does not repeat the table under test. */
  private static boolean javaAccepts(Method target, Object value) {
    try {
      target.invoke(null, value);
      return true;
    } catch (IllegalArgumentException e) {
      return false;
    } catch (ReflectiveOperationException e) {
      throw new AssertionError(e);
    }
  }

  @Test(dataProvider = "primitiveConversions")
  public void primitiveTypeAcceptsWhatMethodInvokeAccepts(
      Class<?> primitive, Object value, boolean expected) {
    assertThat(TypeAssignability.isInstanceOf(primitive, value))
        .as("%s value for a %s parameter", value.getClass().getSimpleName(), primitive)
        .isEqualTo(expected);
  }

  /** Guards the data provider: 8 unboxing conversions, and the 19 widening ones of JLS 5.1.2. */
  @Test
  public void primitiveConversionsCoverEachPair() {
    Object[][] rows = primitiveConversions();
    assertThat(rows.length).isEqualTo(8 * 8);
    assertThat(Arrays.stream(rows).filter(row -> (boolean) row[2])).hasSize(8 + 19);
  }

  @Test
  public void primitiveTypeRejectsNullAndOtherObjects() {
    for (Method target : targets()) {
      Class<?> primitive = target.getParameterTypes()[0];
      assertThat(TypeAssignability.isInstanceOf(primitive, null))
          .as("null, %s", primitive)
          .isFalse();
      assertThat(TypeAssignability.isInstanceOf(primitive, "1"))
          .as("String, %s", primitive)
          .isFalse();
    }
  }

  @Test
  public void voidAcceptsNothing() {
    assertThat(TypeAssignability.isInstanceOf(void.class, null)).isFalse();
    assertThat(TypeAssignability.isInstanceOf(void.class, 1)).isFalse();
  }

  @DataProvider
  public static Object[][] referenceTypes() {
    return new Object[][] {
      {String.class, null, true},
      {Integer.class, null, true},
      {String.class, "a", true},
      {CharSequence.class, "a", true},
      {Object.class, 1, true},
      {Number.class, 1, true},
      {String.class, 1, false},
      // Widening applies to a primitive parameter only: Java does not pass an Integer as a Long.
      {Long.class, 1, false},
      {Object[].class, new String[0], true},
      {int[].class, new int[0], true},
      {long[].class, new int[0], false},
      {Object[].class, new int[0], false},
    };
  }

  @Test(dataProvider = "referenceTypes")
  public void referenceTypeAcceptsItsInstances(Class<?> type, Object value, boolean expected) {
    assertThat(TypeAssignability.isInstanceOf(type, value)).isEqualTo(expected);
  }
}
