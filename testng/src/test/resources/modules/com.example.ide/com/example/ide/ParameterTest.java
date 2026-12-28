package com.example.ide;

import org.testng.annotations.Parameters;
import org.testng.annotations.Test;

public class ParameterTest {

  @Test
  @Parameters("browser")
  public void opens(String browser) {}

  @Test
  public void notSelected() {}
}
