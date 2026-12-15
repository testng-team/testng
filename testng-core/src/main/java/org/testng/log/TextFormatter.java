package org.testng.log;

import java.util.logging.LogRecord;
import java.util.logging.SimpleFormatter;

/**
 * A {@code java.util.logging} formatter that writes only the message of a record, and then a line
 * break. So it leaves out the date, the source, the level and the stack trace that {@link
 * SimpleFormatter} writes by default.
 *
 * @author Cedric Beust, May 2, 2004
 */
public class TextFormatter extends SimpleFormatter {
  @Override
  public synchronized String format(LogRecord record) {
    return record.getMessage() + "\n";
  }
}
