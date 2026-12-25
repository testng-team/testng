package com.example.consumer;

import org.testng.TestNG;

/** Runs TestNG with nothing to run, so TestNG prints its usage text. */
public class NoSuite {

  public static void main(String[] args) {
    new TestNG().run();
  }
}
