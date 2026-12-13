package test.junitreports.issue421;

import org.testng.annotations.Test;

// All the methods have the default priority. The dependencies make TestNG run them in this order:
// golf, charlie, hotel, alpha, foxtrot, bravo, echo, delta. That is not the order of their names.
public class RunOrderSample {

  @Test(dependsOnMethods = "hotel")
  public void alpha() {
    Clock.waitForTheNextMillisecond();
  }

  @Test(dependsOnMethods = "foxtrot")
  public void bravo() {
    Clock.waitForTheNextMillisecond();
  }

  @Test(dependsOnMethods = "golf")
  public void charlie() {
    Clock.waitForTheNextMillisecond();
  }

  @Test(dependsOnMethods = "echo")
  public void delta() {
    Clock.waitForTheNextMillisecond();
  }

  @Test(dependsOnMethods = "bravo")
  public void echo() {
    Clock.waitForTheNextMillisecond();
  }

  @Test(dependsOnMethods = "alpha")
  public void foxtrot() {
    Clock.waitForTheNextMillisecond();
  }

  @Test
  public void golf() {
    Clock.waitForTheNextMillisecond();
  }

  @Test(dependsOnMethods = "charlie")
  public void hotel() {
    Clock.waitForTheNextMillisecond();
  }
}
