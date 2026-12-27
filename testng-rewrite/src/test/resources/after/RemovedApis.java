package x;

import org.testng.IConfigurationListener;
import org.testng.ITestResult;
import org.testng.TestNG;
import org.testng.internal.concurrent.ThreadUtil;

class RemovedApis {
  static class One implements IConfigurationListener {
    @Override
    public void beforeConfiguration(ITestResult tr) {}
  }

  static class Both implements IConfigurationListener {}

  void sourcePath(TestNG testng) {
    testng.run();
  }

  String join() {
    return String.join(",", new String[] {"a", "b"});
  }

  Class<?> internal() {
    return ThreadUtil.class;
  }
}
