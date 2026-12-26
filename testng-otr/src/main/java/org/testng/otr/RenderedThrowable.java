package org.testng.otr;

import java.io.PrintWriter;
import java.io.StringWriter;
import org.jspecify.annotations.Nullable;
import org.testng.ITestResult;

/** The text of an exception. */
final class RenderedThrowable {

  /** The module of TestNG does not export the package of this class, so only its name is used. */
  private static final String TIME_OUT = "org.testng.internal.thread.ThreadTimeoutException";

  private static final int MAX_CAUSES = 1_000;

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

  /**
   * Tells whether a time-out made the result fail, as {@link ITestResult#wasFailureDueToTimeout}
   * does. That method never ends when the causes do not end, for example when they are a cycle.
   * This one reads each cause once, and stops after {@link #MAX_CAUSES}.
   */
  static boolean isTimeOut(ITestResult result) {
    try {
      Throwable cause = result.getThrowable();
      for (int i = 0; i < MAX_CAUSES && cause != null; i++) {
        if (TIME_OUT.equals(cause.getClass().getName())) {
          return true;
        }
        if (cause.getClass() == Throwable.class) {
          return false;
        }
        cause = cause.getCause();
      }
    } catch (Throwable broken) {
      // An exception can override getCause(), and that code can throw anything.
    }
    return false;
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
