package test.timeout;

import org.testng.annotations.Test;

/**
 * An {@code invocationTimeOut} bounds the whole run of an {@code invocationCount}, not each
 * invocation. The budgets keep a wide margin either way, so a slow runner cannot flip a status.
 */
public class InvocationTimeOutSampleTest {

  /** Five naps of 50 ms: 250 ms of work under a 5 s budget. */
  @Test(invocationCount = 5, invocationTimeOut = 5_000)
  public void shouldPass() {
    nap(50);
  }

  /**
   * Five naps of 250 ms: at least 1,250 ms of work under a 500 ms budget. Each nap alone fits the
   * budget, so this fails only when the budget covers all the invocations together.
   */
  @Test(invocationCount = 5, invocationTimeOut = 500)
  public void shouldFail() {
    nap(250);
  }

  private static void nap(long millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException handled) {
      Thread.currentThread().interrupt();
    }
  }
}
