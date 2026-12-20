package test.ignore.issue2868;

import org.testng.annotations.Factory;
import org.testng.annotations.Lazy;

/**
 * The second lazy constructor factory whose product inherits the test method of {@link
 * LazyParentSample}. The metadata that a transformer gives one sibling must not reach the
 * other.
 */
public class LazyOtherChildSample extends LazyParentSample {

  @Factory(lazy = Lazy.TRUE)
  public LazyOtherChildSample() {}
}

