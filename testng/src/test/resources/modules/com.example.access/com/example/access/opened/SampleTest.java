package com.example.access.opened;

import org.testng.ITestNGListener;
import org.testng.annotations.Test;

public class SampleTest implements ITestNGListener {

  @Test
  public void runs() {
    System.out.println("RAN opened");
  }
}
