package com.example.services;

import org.testng.ITestListener;
import org.testng.ITestNGCliRunner;
import org.testng.TestNG;

public class CliRunner implements ITestNGCliRunner {

  @Override
  public TestNG run(String[] argv, ITestListener listener) {
    throw new UnsupportedOperationException();
  }

  @Override
  public void usage() {
    System.out.println("USAGE FROM " + getClass().getModule().getName());
  }
}
