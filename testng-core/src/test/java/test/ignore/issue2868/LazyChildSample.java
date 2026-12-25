package test.ignore.issue2868;

import org.testng.annotations.Factory;
import org.testng.annotations.Lazy;

/**
 * A lazy constructor factory whose product inherits the test method of {@link LazyParentSample}.
 * The instances do not exist when the class scan binds the inherited method, so binding cannot read
 * the instance's class and needs the class of the product that the factory creates.
 */
public class LazyChildSample extends LazyParentSample {

  @Factory(lazy = Lazy.TRUE)
  public LazyChildSample() {}
}
