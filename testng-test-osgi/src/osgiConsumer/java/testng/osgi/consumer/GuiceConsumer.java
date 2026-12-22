package testng.osgi.consumer;

import org.testng.TestListenerAdapter;
import org.testng.TestNG;

/** Runs {@link GuiceSampleTest} through TestNG. */
public class GuiceConsumer implements Runnable {

  @Override
  public void run() {
    TestNG testng = new TestNG(false);
    testng.setUseDefaultListeners(false);
    testng.setVerbose(0);
    testng.setTestClasses(new Class<?>[] {GuiceSampleTest.class});
    TestListenerAdapter results = new TestListenerAdapter();
    testng.addListener(results);
    testng.run();

    if (!results.getFailedTests().isEmpty()) {
      throw new IllegalStateException(results.getFailedTests().get(0).getThrowable());
    }
    if (results.getPassedTests().size() != 1) {
      throw new IllegalStateException("expected one passed test: " + results.getPassedTests());
    }
  }
}
