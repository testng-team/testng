package org.testng.internal.reporters;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * The values that one invocation ran with, as text, for the reporters. {@link
 * ParameterSnapshotRecorder} takes this text when the invocation starts. When there is no stored
 * snapshot, {@link ParameterSnapshots#reportedParametersOf} makes one when a report reads it.
 *
 * <p>This is report data. It is not the arguments that TestNG passed to the method, and it holds
 * only weak references to them. So a later change to those objects does not change a snapshot that
 * TestNG already took. For example, a data provider can give the same changeable row to each
 * invocation, or a test can change a value that it gets. This class keeps the text and not a copy
 * of the object, so it needs nothing from the type of the value. {@code LegacyParameterSnapshotter}
 * keeps a copy only of a value whose class implements {@link Cloneable} and declares {@code
 * clone()} itself.
 *
 * <p>A listener can put another object in the result, for example to hide a password. That is not a
 * change to an object, and the reports must show the new value. See {@link #updatedFrom}.
 *
 * <p>The built-in reports do not all write a value in the same way. So this class holds a {@link
 * ParameterValue} for each value, not a string. The console form and the XML form both come from
 * that one capture. So for the reports that read the stored snapshot, the {@code toString()} method
 * of a value runs once for each invocation, not once for each report.
 *
 * <p>The cost is that, for a stored snapshot, {@link Object#toString()} runs when the invocation
 * starts, not when TestNG writes the report. {@link org.testng.internal.Utils#toString(Object)}
 * says what happens when it throws an exception.
 */
public final class ParameterSnapshot {

  private final int suppliedCount;
  private final int expectedCount;
  private final List<ParameterValue> values;

  private ParameterSnapshot(int suppliedCount, int expectedCount, List<ParameterValue> values) {
    this.suppliedCount = suppliedCount;
    this.expectedCount = expectedCount;
    this.values = values;
  }

  /**
   * Returns the text of the values that an invocation ran with.
   *
   * @param parameters the values that the invocation ran with.
   * @param parameterTypes the types that the method declares. A type decides how TestNG writes the
   *     value.
   * @return the text of the values. Returns {@code null} when there are no values, or when either
   *     array is {@code null}. When the two arrays differ in length, the snapshot holds only the
   *     two counts. See {@link #hasCountMismatch()}.
   */
  public static @Nullable ParameterSnapshot of(
      Object @Nullable [] parameters, Class<?> @Nullable [] parameterTypes) {
    if (parameters == null || parameterTypes == null || parameters.length == 0) {
      return null;
    }
    if (parameters.length != parameterTypes.length) {
      // The data provider gave the wrong number of values, so the values and the types do not pair
      // up. The snapshot keeps both counts, and a reporter reports the difference instead.
      return new ParameterSnapshot(
          parameters.length, parameterTypes.length, Collections.emptyList());
    }
    List<ParameterValue> values = new ArrayList<>(parameters.length);
    for (int i = 0; i < parameters.length; i++) {
      values.add(ParameterValue.of(parameters[i], parameterTypes[i]));
    }
    return new ParameterSnapshot(
        parameters.length, parameterTypes.length, Collections.unmodifiableList(values));
  }

  /**
   * Returns the text to report, now that the result holds {@code parameters}. A value that nobody
   * replaced keeps the text that TestNG captured, even when a test changed its state. TestNG
   * captures the text of each replaced value now.
   *
   * @param parameters the values that the result holds now.
   * @param parameterTypes the types that the method declares.
   * @return this snapshot when nobody replaced a value. Otherwise, the same answer as {@link #of},
   *     with the captured text of the values that did not change.
   */
  @Nullable
  ParameterSnapshot updatedFrom(
      Object @Nullable [] parameters, Class<?> @Nullable [] parameterTypes) {
    if (parameters == null
        || parameterTypes == null
        || parameters.length != suppliedCount
        || parameterTypes.length != expectedCount) {
      return of(parameters, parameterTypes);
    }
    // Most invocations have no replaced value, so copy the list only for the first one.
    List<ParameterValue> updated = null;
    for (int i = 0; i < values.size(); i++) {
      if (!values.get(i).describes(parameters[i])) {
        if (updated == null) {
          updated = new ArrayList<>(values);
        }
        updated.set(i, ParameterValue.of(parameters[i], parameterTypes[i]));
      }
    }
    return updated == null
        ? this
        : new ParameterSnapshot(
            suppliedCount, expectedCount, Collections.unmodifiableList(updated));
  }

  /**
   * Returns whether the invocation got a different number of values than the method declares. Then
   * the snapshot holds no values, and a reporter reports the difference instead.
   *
   * @return {@code true} when the two counts differ.
   */
  public boolean hasCountMismatch() {
    return suppliedCount != expectedCount;
  }

  /**
   * Returns the number of values that the invocation got.
   *
   * @return the number of values.
   */
  public int suppliedCount() {
    return suppliedCount;
  }

  /**
   * Returns the number of parameters that the method declares.
   *
   * @return the number of parameters.
   */
  public int expectedCount() {
    return expectedCount;
  }

  /**
   * Returns the values, in the order of the parameters.
   *
   * @return the values. The list is empty when {@link #hasCountMismatch()} is {@code true}.
   */
  public List<ParameterValue> values() {
    return values;
  }

  /**
   * Returns the values as a console reporter prints them, in the order of the parameters.
   *
   * @return the values. The list is empty when {@link #hasCountMismatch()} is {@code true}.
   */
  public List<String> renderedValues() {
    return values.stream().map(ParameterValue::rendered).collect(Collectors.toList());
  }

  /**
   * Returns the plain text of the values, in the order of the parameters. {@code
   * EmailableReporter2}, {@code TestHTMLReporter} and the {@code jq} reports start from this text.
   *
   * <p>{@link ParameterValue#plain()} returns {@code null} for an object whose {@code toString()}
   * returned {@code null}. {@link org.testng.internal.Utils#toString(Object)} does the same, and a
   * test checks that the two agree. This method decides what a report writes for such a value. It
   * writes the word {@code null}. This method decides it once, so those reports do not each decide
   * it again.
   *
   * @return the values. The list is empty when {@link #hasCountMismatch()} is {@code true}.
   */
  public List<String> plainValues() {
    return values.stream().map(value -> String.valueOf(value.plain())).collect(Collectors.toList());
  }
}
