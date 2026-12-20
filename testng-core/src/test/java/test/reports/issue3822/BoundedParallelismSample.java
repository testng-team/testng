package test.reports.issue3822;

import org.testng.annotations.Test;

public class BoundedParallelismSample {

  @Test
  public void slow() throws InterruptedException {
    Thread.sleep(3_000);
  }
}
