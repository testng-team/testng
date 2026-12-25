package org.testng.internal.reporters;

import java.lang.ref.WeakReference;
import org.jspecify.annotations.Nullable;
import org.testng.internal.Utils;

/**
 * One value that an invocation ran with, in each form that the built-in reports of TestNG write.
 *
 * <p>The forms are different strings:
 *
 * <ul>
 *   <li>{@code TextReporter} and {@code VerboseReporter} describe the value to a person who reads a
 *       console. They put a value in quotes when it is not {@code null} and its declared type is
 *       {@code String}. So {@code "42"} does not look like a number, and an empty string is still
 *       visible.
 *   <li>The XML report writes the value for a program to read. It writes the value itself. For a
 *       {@code null} value, it writes {@code is-null="true"} on the element, not the word.
 *   <li>{@code EmailableReporter2}, {@code TestHTMLReporter} and the {@code jq} reports write the
 *       plain text, with no quotes. They write the word {@code null} for a {@code null} value,
 *       because they have no attribute to state it with.
 * </ul>
 *
 * <p>All three forms start from one text. That is why TestNG captures the value here, and not in
 * each reporter. {@link Utils#toString(Object)} calls the {@code toString()} method of the value
 * once. The other forms come from that text, not from the object. So with a stored snapshot, {@code
 * toString()} runs once for each invocation, however many reports read the snapshot.
 *
 * <p>{@code ParameterValueTest} checks that the console form matches {@link Utils#toString(Object,
 * Class)}, and that the plain form matches {@link Utils#toString(Object)}.
 *
 * <p>This class does not guard the {@code toString()} method of the value. {@link
 * Utils#toString(Object)} guards it, for each caller. So when {@code toString()} throws an
 * exception, the value arrives here already described by its class name and identity hash code.
 * This covers the capture when the invocation starts. It also covers a report that writes the
 * values itself, later. Both give the same text. A {@code toString()} that returns {@code null} is
 * a different case, and nothing guards it. See {@link #plain()}.
 */
public final class ParameterValue {

  /**
   * The value for a parameter that got {@code null}. It has no state, so all such values share it.
   */
  private static final ParameterValue ABSENT = new ParameterValue(null, null, "null");

  /**
   * The object that this text describes, or {@code null} when the parameter got {@code null}. The
   * reference is weak, so a listener can still release a large value during the run.
   */
  private final @Nullable WeakReference<Object> source;

  private final @Nullable String value;
  private final String rendered;

  private ParameterValue(@Nullable Object parameter, @Nullable String value, String rendered) {
    this.source = parameter == null ? null : new WeakReference<>(parameter);
    this.value = value;
    this.rendered = rendered;
  }

  /**
   * Captures one value that an invocation ran with.
   *
   * @param parameter one of the values that the invocation ran with.
   * @param parameterType the type that the method declares for the value. When it is {@code String}
   *     and the value is not {@code null}, the console form puts the value in quotes.
   * @return each form of the value.
   */
  public static ParameterValue of(@Nullable Object parameter, Class<?> parameterType) {
    if (parameter == null) {
      return ABSENT;
    }
    @Nullable String value = Utils.toString(parameter);
    // Utils turns the object into text, and then adds the console form, such as the quotes. Here
    // it gets the text back, not the object. So only the second step runs. A String is its own
    // text, so the toString() method of the value does not run again. When toString() returned
    // null, Utils treats the text as empty. Passing "" keeps that result.
    return new ParameterValue(
        parameter, value, Utils.toString(value == null ? "" : value, parameterType));
  }

  /**
   * Returns whether the invocation got {@code null} for this parameter. The XML report states this
   * with an attribute.
   *
   * @return {@code true} when the value is {@code null}.
   */
  public boolean isNull() {
    return source == null;
  }

  /**
   * Returns whether this text describes {@code parameter} itself, and not an equal object. It stays
   * {@code true} when a test changes the state of the object.
   *
   * @param parameter a value that a result holds now.
   * @return {@code true} when TestNG captured this text from {@code parameter}.
   */
  boolean describes(@Nullable Object parameter) {
    return parameter == null ? source == null : source != null && source.refersTo(parameter);
  }

  /**
   * Returns the value as the XML report writes it, without the console form. A {@code String} has
   * no quotes, and an array shows its contents.
   *
   * @return the text of the value. Do not use it when {@link #isNull()} is {@code true}. It is
   *     {@code null} for an object whose {@code toString()} returned {@code null}. The XML report
   *     writes the word {@code null} for that value.
   */
  public @Nullable String value() {
    return value;
  }

  /**
   * Returns the value as {@code TextReporter} and {@code VerboseReporter} print it.
   *
   * @return the console form of the value.
   */
  public String rendered() {
    return rendered;
  }

  /**
   * Returns the plain text of the value, before a report adds its own form. This is what {@link
   * Utils#toString(Object)} returns for the value. For a {@code null} value, it is the word {@code
   * null}. {@code EmailableReporter2}, {@code TestHTMLReporter} and the {@code jq} reports start
   * from this form.
   *
   * <p>{@link ParameterSnapshot#plainValues()} decides what a report writes when this method
   * returns {@code null}. Use that method, unless you need the {@code null} itself.
   *
   * @return the plain text. It is {@code null} for an object whose {@code toString()} returned
   *     {@code null}. {@link Utils#toString(Object)} does the same, and a test checks that the two
   *     agree.
   */
  public @Nullable String plain() {
    return isNull() ? "null" : value;
  }
}
