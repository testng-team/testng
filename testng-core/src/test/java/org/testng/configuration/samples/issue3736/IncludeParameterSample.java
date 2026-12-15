package org.testng.configuration.samples.issue3736;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Factory;
import org.testng.annotations.Optional;
import org.testng.annotations.Parameters;
import org.testng.annotations.Test;

/**
 * Two instances of one class, whose two test methods each get a value of the parameter from their
 * {@code <include>} tag.
 */
public class IncludeParameterSample {

  /** The instance, the method and the value of the parameter that it got, as the methods ran. */
  public static final List<String> VALUES = new CopyOnWriteArrayList<>();

  private final String name;

  public IncludeParameterSample(String name) {
    this.name = name;
  }

  @Factory
  public static Object[] instances() {
    return new Object[] {new IncludeParameterSample("one"), new IncludeParameterSample("two")};
  }

  @BeforeClass
  @Parameters("p")
  public void beforeClass(@Optional("none") String p) {
    VALUES.add(name + " beforeClass " + p);
  }

  @Test
  @Parameters("p")
  public void a(@Optional("none") String p) {
    VALUES.add(name + " a " + p);
  }

  @Test
  @Parameters("p")
  public void b(@Optional("none") String p) {
    VALUES.add(name + " b " + p);
  }

  @AfterClass
  @Parameters("p")
  public void afterClass(@Optional("none") String p) {
    VALUES.add(name + " afterClass " + p);
  }

  @Override
  public String toString() {
    return name;
  }
}
