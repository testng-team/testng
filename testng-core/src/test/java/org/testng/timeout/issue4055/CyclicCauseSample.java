package org.testng.timeout.issue4055;

import org.testng.annotations.Test;
import org.testng.internal.thread.ThreadTimeoutException;

public class CyclicCauseSample {

  @Test
  public void failure() {
    Exception first = new IllegalStateException("first");
    first.initCause(new IllegalStateException("second", first));
    throw new IllegalStateException("top", first);
  }

  @Test
  public void timeOut() {
    Exception cause = new IllegalStateException("cause");
    ThreadTimeoutException timeOut = new ThreadTimeoutException("time-out", cause);
    cause.initCause(timeOut);
    throw new IllegalStateException("top", cause);
  }
}
