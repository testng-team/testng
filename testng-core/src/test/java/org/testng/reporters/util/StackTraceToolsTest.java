package org.testng.reporters.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.testng.ITestClass;
import org.testng.ITestNGMethod;
import org.testng.annotations.Test;
import org.testng.internal.ConstructorOrMethod;

public class StackTraceToolsTest {

  static class Base {
    public void inherited() {}
  }

  static class Child extends Base {
    public void declared() {}
  }

  private static ITestNGMethod method(String methodName, Class<?> declaringClass)
      throws NoSuchMethodException {
    ITestClass testClass = mock(ITestClass.class);
    when(testClass.getName()).thenReturn(Child.class.getName());
    ITestNGMethod method = mock(ITestNGMethod.class);
    when(method.getTestClass()).thenReturn(testClass);
    when(method.getMethodName()).thenReturn(methodName);
    when(method.getConstructorOrMethod())
        .thenReturn(new ConstructorOrMethod(declaringClass.getMethod(methodName)));
    return method;
  }

  private static StackTraceElement frame(Class<?> clazz, String methodName) {
    return new StackTraceElement(clazz.getName(), methodName, "Sample.java", 1);
  }

  @Test
  public void getTestRootFindsAnInheritedTestMethod() throws NoSuchMethodException {
    StackTraceElement[] stack = {
      frame(Base.class, "show"),
      frame(Base.class, "inherited"),
      frame(Child.class, "run"),
      new StackTraceElement("org.testng.TestNG", "main", "TestNG.java", 1)
    };

    assertThat(StackTraceTools.getTestRoot(stack, method("inherited", Base.class))).isEqualTo(1);
    assertThat(StackTraceTools.getTestNGInfrastructure(stack, method("inherited", Base.class)))
        .containsExactly(stack[1], stack[2], stack[3]);
  }

  @Test
  public void getTestRootFindsADeclaredTestMethod() throws NoSuchMethodException {
    StackTraceElement[] stack = {
      frame(Child.class, "show"),
      frame(Child.class, "declared"),
      new StackTraceElement("org.testng.TestNG", "main", "TestNG.java", 1)
    };

    assertThat(StackTraceTools.getTestRoot(stack, method("declared", Child.class))).isEqualTo(1);
  }

  @Test
  public void getTestRootFallsBackToTheLastFrameWhenTheMethodIsAbsent()
      throws NoSuchMethodException {
    StackTraceElement[] stack = {
      frame(Base.class, "show"),
      new StackTraceElement("org.testng.TestNG", "main", "TestNG.java", 1)
    };

    assertThat(StackTraceTools.getTestRoot(stack, method("inherited", Base.class)))
        .isEqualTo(stack.length - 1);
  }

  @Test
  public void getTestRootHandlesNullInputs() throws NoSuchMethodException {
    assertThat(StackTraceTools.getTestRoot(null, method("inherited", Base.class))).isEqualTo(-1);
    assertThat(StackTraceTools.getTestRoot(new StackTraceElement[0], null)).isEqualTo(-1);
    assertThat(StackTraceTools.getTestNGInfrastructure(null, null)).isEmpty();
  }
}
