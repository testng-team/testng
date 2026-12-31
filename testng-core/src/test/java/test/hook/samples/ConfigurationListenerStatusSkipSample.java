package test.hook.samples;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

public class ConfigurationListenerStatusSkipSample {

  @BeforeMethod
  public void bm() {}

  @Test
  public void hookWasNotRun() {}
}
