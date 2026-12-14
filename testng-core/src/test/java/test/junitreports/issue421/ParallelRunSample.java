package test.junitreports.issue421;

import org.testng.annotations.Test;

// Independent methods with the default priority, for a run with parallel="methods".
public class ParallelRunSample {

  @Test
  public void one() {
    Clock.waitForTheNextMillisecond();
  }

  @Test
  public void two() {
    Clock.waitForTheNextMillisecond();
  }

  @Test
  public void three() {
    Clock.waitForTheNextMillisecond();
  }

  @Test
  public void four() {
    Clock.waitForTheNextMillisecond();
  }

  @Test
  public void five() {
    Clock.waitForTheNextMillisecond();
  }

  @Test
  public void six() {
    Clock.waitForTheNextMillisecond();
  }

  @Test
  public void seven() {
    Clock.waitForTheNextMillisecond();
  }

  @Test
  public void eight() {
    Clock.waitForTheNextMillisecond();
  }
}
