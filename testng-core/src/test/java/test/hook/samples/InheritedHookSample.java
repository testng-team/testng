package test.hook.samples;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.testng.IConfigurable;
import org.testng.IConfigureCallBack;
import org.testng.IHookCallBack;
import org.testng.IHookable;
import org.testng.ITestResult;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

public class InheritedHookSample {

  public static class Base {
    protected final List<String> calls = new CopyOnWriteArrayList<>();

    public List<String> getCalls() {
      return calls;
    }

    @BeforeMethod
    public void inheritedSetUp() {
      calls.add("body:inheritedSetUp");
    }

    @Test
    public void inheritedTest() {
      calls.add("body:inheritedTest");
    }
  }

  public static class Plain extends Base {
    @BeforeMethod
    public void ownSetUp() {
      calls.add("body:ownSetUp");
    }

    @Test
    public void ownTest() {
      calls.add("body:ownTest");
    }
  }

  public static class Hooked extends Base implements IHookable, IConfigurable {
    @BeforeMethod
    public void ownSetUp() {
      calls.add("body:ownSetUp");
    }

    @Test
    public void ownTest() {
      calls.add("body:ownTest");
    }

    @Override
    public void run(IHookCallBack callback, ITestResult result) {
      testHook(callback, result, "instance");
    }

    @Override
    public void run(IConfigureCallBack callback, ITestResult result) {
      configurationHook(callback, result, "instance");
    }
  }

  public static class GlobalHooks implements IHookable, IConfigurable {
    @Override
    public void run(IHookCallBack callback, ITestResult result) {
      testHook(callback, result, "global");
    }

    @Override
    public void run(IConfigureCallBack callback, ITestResult result) {
      configurationHook(callback, result, "global");
    }
  }

  private static void testHook(IHookCallBack callback, ITestResult result, String source) {
    Base instance = (Base) result.getInstance();
    String call = source + ":test:" + result.getMethod().getMethodName();
    instance.calls.add(call);
    callback.runTestMethod(result);
    instance.calls.add(call + ":returned");
  }

  private static void configurationHook(
      IConfigureCallBack callback, ITestResult result, String source) {
    Base instance = (Base) result.getInstance();
    String call = source + ":configuration:" + result.getMethod().getMethodName();
    instance.calls.add(call);
    callback.runConfigurationMethod(result);
    instance.calls.add(call + ":returned");
  }
}
