package org.testng.listeners.samples.issue4034.com.intellij.rt;

import org.testng.listeners.samples.issue4034.Recorder;

/**
 * TestNG takes this for the listener of an IDE, because the name of its package contains {@code
 * com.intellij.rt}.
 */
public class IdeListener extends Recorder {
  public IdeListener() {
    super("ide");
  }

  @Override
  public int listenerOrder() {
    return -100;
  }
}
