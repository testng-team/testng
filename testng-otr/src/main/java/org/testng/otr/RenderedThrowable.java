package org.testng.otr;

import java.io.PrintWriter;
import java.io.StringWriter;
import org.jspecify.annotations.Nullable;

/** The text of an exception. */
final class RenderedThrowable {

  final String type;
  final boolean assertionError;
  final String stackTrace;

  private RenderedThrowable(String type, boolean assertionError, String stackTrace) {
    this.type = type;
    this.assertionError = assertionError;
    this.stackTrace = stackTrace;
  }

  static @Nullable RenderedThrowable of(@Nullable Throwable throwable) {
    if (throwable == null) {
      return null;
    }
    String type = throwable.getClass().getName();
    return new RenderedThrowable(type, throwable instanceof AssertionError, print(throwable, type));
  }

  private static String print(Throwable throwable, String type) {
    try {
      StringWriter text = new StringWriter();
      throwable.printStackTrace(new PrintWriter(text, true));
      return text.toString();
    } catch (Throwable broken) {
      // An exception can override getMessage() or printStackTrace(), and that code can throw
      // anything. The report must not change the result of the test.
      return type + " (its stack trace could not be printed: " + broken.getClass().getName() + ")";
    }
  }
}
