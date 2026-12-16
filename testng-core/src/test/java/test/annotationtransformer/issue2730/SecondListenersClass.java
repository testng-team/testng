package test.annotationtransformer.issue2730;

import org.testng.annotations.Test;

public class SecondListenersClass implements WithListeners {

  @Test
  public void second() {}
}
