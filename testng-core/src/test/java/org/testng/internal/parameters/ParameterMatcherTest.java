package org.testng.internal.parameters;

import static org.assertj.core.api.Assertions.assertThat;
import static org.testng.internal.parameters.ParameterMatcher.exactMatch;
import static org.testng.internal.parameters.ParameterMatcher.matchArrayEnding;

import java.lang.reflect.Parameter;
import java.util.Arrays;
import org.jspecify.annotations.Nullable;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class ParameterMatcherTest {

  @SuppressWarnings("unused")
  private interface Targets {
    void none();

    void text(String text);

    void number(int number);

    void textAndLong(String text, long number);

    void strings(String... values);

    void textAndLongs(String text, long... values);

    void arrayFirst(long[] values, String text);
  }

  private static Parameter[] parametersOf(String method) {
    return Arrays.stream(Targets.class.getDeclaredMethods())
        .filter(candidate -> candidate.getName().equals(method))
        .findFirst()
        .orElseThrow()
        .getParameters();
  }

  private static @Nullable Object[] args(@Nullable Object... args) {
    return args;
  }

  @DataProvider
  public static Object[][] exactRows() {
    return new Object[][] {
      {"none", args(), true},
      {"none", args("a"), false},
      {"text", args("a"), true},
      {"text", args((Object) null), true},
      {"text", args(), false},
      {"number", args(1), true},
      {"number", args((Object) null), false},
      {"textAndLong", args("a", 1), true},
      {"textAndLong", args("a", 1d), false},
      {"textAndLong", args(1, 1), false},
      {"textAndLong", args("a"), false},
      {"textAndLong", args("a", 1, 2), false},
      // The array is one argument here. Only matchArrayEnding takes its elements one by one.
      {"textAndLongs", args("a", new long[] {1, 2}), true},
      {"textAndLongs", args("a", 1), false},
    };
  }

  @Test(dataProvider = "exactRows")
  public void exactMatchComparesOneToOne(String method, @Nullable Object[] args, boolean expected) {
    assertThat(exactMatch(parametersOf(method), args)).isEqualTo(expected);
  }

  @DataProvider
  public static Object[][] arrayEndingRows() {
    return new Object[][] {
      {"none", args(), false},
      {"none", args("a"), false},
      {"textAndLong", args("a", 1L), false},
      {"arrayFirst", args(new long[] {1}, "a"), false},
      {"strings", args("a"), true},
      {"strings", args("a", null, "b"), true},
      {"strings", args(), false},
      {"strings", args("a", 1), false},
      // The array itself is not an element of the array.
      {"strings", args((Object) new String[] {"a"}), false},
      {"textAndLongs", args("a", 1), true},
      {"textAndLongs", args("a", 1L, (short) 2, 'c'), true},
      {"textAndLongs", args("a"), false},
      {"textAndLongs", args(1, 1L), false},
      {"textAndLongs", args("a", 1L, null), false},
      {"textAndLongs", args("a", 1L, 2d), false},
    };
  }

  @Test(dataProvider = "arrayEndingRows")
  public void matchArrayEndingComparesTheTrailingArgumentsWithTheElementType(
      String method, @Nullable Object[] args, boolean expected) {
    assertThat(matchArrayEnding(parametersOf(method), args)).isEqualTo(expected);
  }
}
