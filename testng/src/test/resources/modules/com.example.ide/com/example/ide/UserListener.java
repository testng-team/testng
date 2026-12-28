package com.example.ide;

import org.testng.ISuite;
import org.testng.ISuiteListener;

/** A listener of the project that the IDE runs. */
public class UserListener implements ISuiteListener {

  @Override
  public void onStart(ISuite suite) {
    System.out.println("USER LISTENER");
  }
}
