package org.testng.methods.samples.issue4028;

import java.lang.reflect.Executable;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Factory;
import org.testng.annotations.Test;

public class ExecutableSample {

  /** Records what each object that TestNG gives to a user describes. */
  public static class Recorder implements IInvokedMethodListener {

    public static final List<Executable> EXECUTABLES = new CopyOnWriteArrayList<>();

    @Override
    public void beforeInvocation(IInvokedMethod method, ITestResult testResult) {
      EXECUTABLES.add(method.getTestMethod().getExecutable());
    }
  }

  @Factory(dataProvider = "names")
  public ExecutableSample(String name) {}

  @DataProvider
  public static Object[][] names(ITestNGMethod factory) {
    Recorder.EXECUTABLES.add(factory.getExecutable());
    return new Object[][] {{"one"}};
  }

  @BeforeMethod
  public void configuration() {}

  @Test
  public void test() {}
}
