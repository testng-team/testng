package org.testng.otr;

import java.util.Arrays;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;

/** A logical invocation: one node of the report, with one attempt or more. */
final class Invocation {

  /**
   * What the results of all the attempts of an invocation have in common. TestNG gives no id for a
   * logical invocation. But the attempts of an invocation run one after the other, with the same
   * method object and the same row. So after a retried attempt, the next result with the same key
   * is the next attempt.
   *
   * <p>This is how TestNG works today. No interface of TestNG promises it (GITHUB-3659).
   */
  static final class Key {

    private static final int NO_ROW = -1;

    private final ITestNGMethod method;
    private final int row;

    private Key(ITestNGMethod method, int row) {
      this.method = method;
      this.row = row;
    }

    static Key of(ITestResult result) {
      ITestNGMethod method = result.getMethod();
      return new Key(method, hasRows(method) ? result.getParameterIndex() : NO_ROW);
    }

    /** The index of the row, or {@code null} when there is no row, or no index. */
    @Nullable
    Integer rowIndex() {
      return row < 0 ? null : row;
    }

    /** A result of a data-driven method can come without the index of its row. */
    boolean isRowUnknown() {
      return row < 0 && hasRows(method);
    }

    // Two instances of a factory, and two clones of a method that runs on a pool, have methods that
    // are equal. Only the identity of the object tells them apart.
    @SuppressWarnings("ReferenceEquality")
    boolean isSameMethod(Key other) {
      return method == other.method;
    }

    @Override
    public boolean equals(@Nullable Object other) {
      return other instanceof Key && isSameMethod((Key) other) && row == ((Key) other).row;
    }

    @Override
    public int hashCode() {
      return 31 * System.identityHashCode(method) + row;
    }

    private static boolean hasRows(ITestNGMethod method) {
      return method.isDataDriven();
    }
  }

  /** A finished attempt, with everything that needs the code of the user already read. */
  record Attempt(
      ITestResult result,
      @Nullable RenderedThrowable thrown,
      boolean timedOut,
      List<String> parameters,
      List<ITestNGMethod> skipCauses) {}

  final String id;
  final Key key;

  /** False when TestNG does not tell which attempts belong to this invocation. */
  final boolean historyKnown;

  int attempts = 1;

  Invocation(String id, Key key, boolean historyKnown) {
    this.id = id;
    this.key = key;
    this.historyKnown = historyKnown;
  }

  static String parameterTypes(ITestNGMethod method) {
    return String.join(
        ", ", Arrays.stream(method.getParameterTypes()).map(Class::getName).toList());
  }
}
