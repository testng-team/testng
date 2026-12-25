package com.example.consumer;

import org.testng.ISuite;
import org.testng.ISuiteListener;
import org.testng.annotations.Listeners;

@Listeners(ListenedTest.Listener.class)
public class ListenedTest extends ConsumerTest {

  public static class Listener implements ISuiteListener {

    @Override
    public void onStart(ISuite suite) {
      System.out.println("LISTENER IN " + getClass().getModule().getName());
    }
  }
}
