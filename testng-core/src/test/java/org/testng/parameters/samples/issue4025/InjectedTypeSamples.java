package org.testng.parameters.samples.issue4025;

import java.lang.reflect.Method;
import org.testng.ITestContext;
import org.testng.ITestResult;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Factory;
import org.testng.annotations.Parameters;
import org.testng.annotations.Test;
import org.testng.xml.XmlTest;

/** Classes whose constructor has a parameter of a type that TestNG injects into methods. */
public class InjectedTypeSamples {

  private InjectedTypeSamples() {}

  /** One name for the parameter that is not injected. */
  public static class NameForTheOtherParameter {
    @Parameters("p")
    public NameForTheOtherParameter(Method method, String p) {}

    @Test
    public void test() {}
  }

  /** One name for each parameter. */
  public static class NameForEachParameter {
    @Parameters({"p", "p"})
    public NameForEachParameter(ITestContext context, String p) {}

    @Test
    public void test() {}
  }

  public static class TakesXmlTest {
    @Parameters("p")
    public TakesXmlTest(XmlTest test) {}

    @Test
    public void test() {}
  }

  public static class TakesResult {
    @Parameters("p")
    public TakesResult(ITestResult result) {}

    @Test
    public void test() {}
  }

  public static class TakesArray {
    @Parameters("p")
    public TakesArray(Object[] values) {}

    @Test
    public void test() {}
  }

  public static class TakesTwo {
    @Parameters({"p", "p", "p"})
    public TakesTwo(ITestContext context, String p, Method method) {}

    @Test
    public void test() {}
  }

  /** The row of the data provider gives the method, so TestNG does not need to inject it. */
  public static class FactoryWithAMethodInTheRow {
    private final Method method;

    @Factory(dataProvider = "rows")
    public FactoryWithAMethodInTheRow(int number, Method method) {
      this.method = method;
    }

    @DataProvider
    public static Object[][] rows() throws NoSuchMethodException {
      return new Object[][] {{1, FactoryWithAMethodInTheRow.class.getMethod("test")}};
    }

    @Test
    public void test() {
      if (!method.getName().equals("test")) {
        throw new AssertionError("Unexpected method " + method);
      }
    }
  }

  /**
   * With {@code @Factory}, the row gives all the arguments. TestNG still wants one name in
   * {@code @Parameters} for each parameter, but does not use the names.
   */
  public static class FactoryWithParameters {
    private final Method method;

    @Parameters({"unused", "unusedToo"})
    @Factory(dataProvider = "rows")
    public FactoryWithParameters(int number, Method method) {
      this.method = method;
    }

    @DataProvider
    public static Object[][] rows() throws NoSuchMethodException {
      return new Object[][] {{1, FactoryWithParameters.class.getMethod("test")}};
    }

    @Test
    public void test() {
      if (!method.getName().equals("test")) {
        throw new AssertionError("Unexpected method " + method);
      }
    }
  }
}
