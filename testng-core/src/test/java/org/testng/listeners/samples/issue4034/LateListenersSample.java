package org.testng.listeners.samples.issue4034;

import java.util.ArrayList;
import java.util.List;
import org.testng.IExecutionListener;
import org.testng.annotations.Listeners;
import org.testng.annotations.Test;

@Listeners({LateListenersSample.Last.class, LateListenersSample.First.class})
public class LateListenersSample {
  public static final List<String> CALLS = new ArrayList<>();

  @Test
  public void test() {}

  public static class First implements IExecutionListener {
    @Override
    public int listenerOrder() {
      return -1;
    }

    @Override
    public void onExecutionStart() {
      CALLS.add("start first");
    }

    @Override
    public void onExecutionFinish() {
      CALLS.add("finish first");
    }
  }

  public static class Last implements IExecutionListener {
    @Override
    public int listenerOrder() {
      return 1;
    }

    @Override
    public void onExecutionStart() {
      CALLS.add("start last");
    }

    @Override
    public void onExecutionFinish() {
      CALLS.add("finish last");
    }
  }
}
