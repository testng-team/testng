package x;

import org.testng.IConfigurationListener;
import org.testng.IConfigurationListener2;
import org.testng.ITestResult;
import org.testng.TestNG;
import org.testng.internal.thread.ThreadUtil;
import org.testng.util.Strings;

class RemovedApis {
  static class One implements IConfigurationListener2 {
    @Override
    public void beforeConfiguration(ITestResult tr) {}
  }

  static class Both implements IConfigurationListener2, IConfigurationListener {}

  void sourcePath(TestNG testng) {
    testng.setSourcePath("src");
    testng.run();
  }

  String join() {
    return Strings.join(",", new String[] {"a", "b"});
  }

  Class<?> internal() {
    return ThreadUtil.class;
  }
}
