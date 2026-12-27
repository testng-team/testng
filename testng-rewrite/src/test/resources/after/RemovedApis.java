package x;

import org.testng.IConfigurationListener;
import org.testng.ITestResult;
import org.testng.TestNG;
import org.testng.internal.ClassLookup;
import org.testng.internal.concurrent.ThreadUtil;
import org.testng.internal.reflect.MethodDiscovery;
import org.testng.internal.reflect.TypeAssignability;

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

  boolean lookup(Object value) {
    Class<?> type = ClassLookup.forName("x.RemovedApis");
    return TypeAssignability.isInstanceOf(type, value) && MethodDiscovery.getAvailableMethods(type).isEmpty();
  }
}
