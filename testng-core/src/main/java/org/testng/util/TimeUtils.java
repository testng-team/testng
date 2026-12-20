package org.testng.util;

import java.text.SimpleDateFormat;
import java.time.Duration;
import java.time.Instant;
import java.util.TimeZone;
import java.util.function.Supplier;
import org.testng.internal.RuntimeBehavior;
import org.testng.internal.Utils;

/** Helpers that format a time and measure how long a task takes. */
public final class TimeUtils {
  private TimeUtils() {}

  /**
   * Formats a time in the time zone of {@link RuntimeBehavior#getTimeZone()}. That is the zone that
   * the {@code testng.timezone} system property names, or the default zone of the JVM. For a name
   * that {@link TimeZone} does not know, the zone is GMT.
   *
   * @param timeInMilliSeconds the time in milliseconds since the epoch
   * @param format a pattern for {@link SimpleDateFormat}
   * @return the formatted time
   */
  public static String formatTimeInLocalOrSpecifiedTimeZone(
      long timeInMilliSeconds, String format) {
    SimpleDateFormat sdf = new SimpleDateFormat(format);
    TimeZone timeZone = RuntimeBehavior.getTimeZone();
    sdf.setTimeZone(timeZone);
    return sdf.format(timeInMilliSeconds);
  }

  /** A task that returns nothing, for {@link #computeAndShowTime(String, Task)}. */
  @FunctionalInterface
  public interface Task {

    /** Runs the task. */
    void execute();
  }

  /**
   * Runs a task and logs how long it took. See {@link #computeAndShowTime(String, Supplier)}.
   *
   * @param msg the text at the start of the message, after the {@code [Utils]} prefix
   * @param task the task to run
   */
  public static void computeAndShowTime(String msg, Task task) {
    computeAndShowTime(
        msg,
        () -> {
          task.execute();
          return null;
        });
  }

  /**
   * Runs a task, logs how long it took, and returns its value.
   *
   * <p>The log line is "{@code [Utils] <msg> took <n> ms.}". When the task takes more than 20
   * seconds, a second line warns about a slow call. Both lines go through {@link
   * Utils#log(String)}, so they show only at verbose level 2 or more. The lines are also logged
   * when the task throws.
   *
   * @param msg the text at the start of the message, after the {@code [Utils]} prefix
   * @param task the task to run
   * @param <T> the type of the value that the task returns
   * @return the value that the task returns
   */
  public static <T> T computeAndShowTime(String msg, Supplier<T> task) {
    Instant start = Instant.now();
    try {
      return task.get();
    } finally {
      Instant finish = Instant.now();
      long timeElapsed = Duration.between(start, finish).toMillis();
      String text = msg + " took " + timeElapsed + " ms.";
      Utils.log(text);
      if (timeElapsed > 20000) {
        Utils.log("[WARNING] Probable slow call ( > 20 seconds): " + text);
      }
    }
  }
}
