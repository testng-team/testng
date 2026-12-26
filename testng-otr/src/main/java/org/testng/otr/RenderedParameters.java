package org.testng.otr;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/** Turns the parameters of an invocation into texts of a limited length. */
final class RenderedParameters {

  static final int MAX_LENGTH = 500;

  private RenderedParameters() {}

  static List<String> of(Object[] parameters) {
    return Stream.of(parameters).map(RenderedParameters::render).toList();
  }

  private static String render(Object parameter) {
    String text;
    try {
      // The array around the value makes deepToString print any kind of array. Drop its brackets.
      String wrapped = Arrays.deepToString(new Object[] {parameter});
      text = wrapped.substring(1, wrapped.length() - 1);
    } catch (Throwable broken) {
      // The toString() of a parameter is code of the user, and can throw anything.
      return "(toString() threw " + broken.getClass().getName() + ")";
    }
    return text.length() <= MAX_LENGTH ? text : text.substring(0, MAX_LENGTH) + "... (truncated)";
  }
}
