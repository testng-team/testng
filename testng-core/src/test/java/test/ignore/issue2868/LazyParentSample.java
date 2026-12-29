package test.ignore.issue2868;

import org.testng.annotations.Test;

/**
 * Declares the test method that a lazy factory product inherits. The method carries its own
 * {@code @Test}, so the annotation lookup is about the method and the class that runs it.
 */
public class LazyParentSample {

  @Test
  public void inherited() {}
}
