package org.testng.log;

import java.util.logging.LogRecord;
import java.util.logging.SimpleFormatter;

/**
 * A {@code java.util.logging} formatter that writes only the message of a record, and then a line
 * break. The default formatter of {@code java.util.logging} writes each record on two lines.
 *
 * @author Cedric Beust, May 2, 2004
 */
public class TextFormatter extends SimpleFormatter {
  @Override
  public synchronized String format(LogRecord record) {
    return record.getMessage() + "\n";
  }
}
