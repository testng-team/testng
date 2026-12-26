package com.example.access.closed;

import org.testng.ITestNGListener;
import org.testng.annotations.Test;

public class SampleTest implements ITestNGListener {

  @Test
  public void runs() {
    System.out.println("RAN closed");
  }
}
