package com.example.services;

import org.testng.IExecutionListener;

public class Listener implements IExecutionListener {

  @Override
  public void onExecutionStart() {
    System.out.println("LISTENER FROM " + getClass().getModule().getName());
  }
}
