package com.example.ide;

import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import org.testng.annotations.Test;

/** Each method waits for the other one, so they pass only when they run at the same time. */
public class ParallelTest {

  private static final CyclicBarrier BOTH = new CyclicBarrier(2);

  @Test
  public void first() throws Exception {
    BOTH.await(20, TimeUnit.SECONDS);
  }

  @Test
  public void second() throws Exception {
    BOTH.await(20, TimeUnit.SECONDS);
  }
}
