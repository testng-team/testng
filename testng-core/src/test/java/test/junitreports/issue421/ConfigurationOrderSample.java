package test.junitreports.issue421;

import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

// The @BeforeClass method fails, so TestNG skips the test method. It still runs the three
// @AfterClass methods, which fail too. TestNG runs them in the order of their names, not in the
// order in which they are declared.
public class ConfigurationOrderSample {

  @AfterClass(alwaysRun = true)
  public void closeServer() {
    throw new IllegalStateException("closeServer");
  }

  @BeforeClass
  public void openResources() {
    throw new IllegalStateException("openResources");
  }

  @AfterClass(alwaysRun = true)
  public void closeDatabase() {
    throw new IllegalStateException("closeDatabase");
  }

  @Test
  public void test() {}

  @AfterClass(alwaysRun = true)
  public void closeFiles() {
    throw new IllegalStateException("closeFiles");
  }
}
