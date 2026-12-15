package test.junitreports.issue421;

final class Clock {

  private Clock() {}

  // TestNG records the start of a test result in milliseconds. A method that calls this returns
  // only after the clock has moved on, so the next method that starts gets a later start time.
  // This waits for the clock itself rather than for a fixed time, so a coarse clock only makes it
  // wait longer.
  static void waitForTheNextMillisecond() {
    long entered = System.currentTimeMillis();
    while (System.currentTimeMillis() <= entered) {
      Thread.onSpinWait();
    }
  }
}
