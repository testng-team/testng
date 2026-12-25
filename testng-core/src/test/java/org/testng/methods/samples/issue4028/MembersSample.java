package org.testng.methods.samples.issue4028;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.testng.IConstructorOrMethod;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Factory;
import org.testng.annotations.Test;

public class MembersSample {

  /** Records what each object that TestNG gives to a user describes. */
  public static class Recorder implements IInvokedMethodListener {

    public static final List<IConstructorOrMethod> MEMBERS = new CopyOnWriteArrayList<>();

    @Override
    public void beforeInvocation(IInvokedMethod method, ITestResult testResult) {
      MEMBERS.add(method.getTestMethod().getConstructorOrMethod());
    }
  }

  @Factory(dataProvider = "names")
  public MembersSample(String name) {}

  @DataProvider
  public static Object[][] names(ITestNGMethod factory) {
    Recorder.MEMBERS.add(factory.getConstructorOrMethod());
    return new Object[][] {{"one"}};
  }

  @BeforeMethod
  public void configuration() {}

  @Test
  public void test() {}
}
