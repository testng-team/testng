package com.example.access.exported;

import org.testng.ITestNGListener;
import org.testng.annotations.Test;

public class SampleTest implements ITestNGListener {

  @Test
  public void runs() {
    System.out.println("RAN exported");
  }
}
