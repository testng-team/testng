package testng.osgi.consumer.asserts2;

import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;

/** Runs {@link Asserts2SampleTest} with TestNG and checks the results through a listener. */
public class Asserts2Consumer implements Runnable {

  @Override
  public void run() {
    TestNG testng = new TestNG(false);
    testng.setUseDefaultListeners(false);
    testng.setVerbose(0);
    testng.setTestClasses(new Class<?>[] {Asserts2SampleTest.class});
    TestListenerAdapter results = new TestListenerAdapter();
    testng.addListener(results);
    testng.run();

    if (results.getPassedTests().size() != 2 || results.getFailedTests().size() != 1) {
      throw new IllegalStateException(
          "passed: " + results.getPassedTests() + ", failed: " + results.getFailedTests());
    }
    ITestResult failure = results.getFailedTests().get(0);
    if (!(failure.getThrowable() instanceof AssertionError)
        || !failure.getThrowable().getMessage().contains("fails on purpose")) {
      throw new IllegalStateException(
          "assertFails did not fail with its assertion", failure.getThrowable());
    }
  }
}
