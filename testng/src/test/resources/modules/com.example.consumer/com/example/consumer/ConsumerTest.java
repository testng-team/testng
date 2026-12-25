package com.example.consumer;

import org.testng.annotations.Test;

public class ConsumerTest {

  @Test
  public void runs() {
    System.out.println(
        "RAN IN "
            + getClass().getModule().getName()
            + " WITH "
            + Test.class.getModule().getName());
  }
}
