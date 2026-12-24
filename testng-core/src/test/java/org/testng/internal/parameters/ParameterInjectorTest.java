package org.testng.internal.parameters;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.testng.internal.parameters.ParameterInjector.filter;
import static org.testng.internal.parameters.ParameterInjector.inject;
import static org.testng.internal.reflect.InjectableParameter.Assistant.ALL_INJECTS;
import static org.testng.internal.reflect.InjectableParameter.Assistant.NONE;

import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.Arrays;
import java.util.EnumSet;
import org.jspecify.annotations.Nullable;
import org.testng.ITestContext;
import org.testng.ITestResult;
import org.testng.TestRunner;
import org.testng.annotations.DataProvider;
import org.testng.annotations.NoInjection;
import org.testng.annotations.Test;
import org.testng.internal.reflect.InjectableParameter;
import org.testng.internal.reflect.MethodMatcherException;
import org.testng.reflect.samples.TestContextJustForTesting;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

public class ParameterInjectorTest {

  private static final Method CURRENT = methodOf("none");

  private interface SubContext extends ITestContext {}

  private interface SubSubContext extends SubContext {}

  private static class SubStub extends TestContextJustForTesting {}

  private static class SubXmlTest extends XmlTest {}

  @SuppressWarnings("unused")
  private interface Targets {
    void none();

    void context(ITestContext value);

    void contextClass(TestRunner value);

    void subContext(SubContext value);

    void subSubContext(SubSubContext value);

    void inheritedContext(SubStub value);

    void result(ITestResult value);

    void xmlTest(XmlTest value);

    void subXmlTest(SubXmlTest value);

    void method(Method value);

    void executable(Executable value);

    void constructor(Constructor<?> value);

    void xmlSuite(XmlSuite value);

    void object(Object value);

    void number(int value);

    void contextNotInjected(@NoInjection ITestContext value);

    void resultNotInjected(@NoInjection ITestResult value);

    void xmlTestNotInjected(@NoInjection XmlTest value);

    void methodNotInjected(@NoInjection Method value);

    void twoContexts(ITestContext first, String text, ITestContext second);

    void twoMethods(Method first, String text, Method second);

    void secondMethodInjected(@NoInjection Method first, Method second);

    void mixed(
        int number,
        ITestContext context,
        Method method,
        String text,
        XmlTest xmlTest,
        ITestResult result);
  }

  @SuppressWarnings("unused")
  private static final class Built {
    Built(ITestContext context, int number) {}
  }

  private static Method methodOf(String name) {
    return Arrays.stream(Targets.class.getDeclaredMethods())
        .filter(candidate -> candidate.getName().equals(name))
        .findFirst()
        .orElseThrow();
  }

  private static Parameter[] parametersOf(String method) {
    return methodOf(method).getParameters();
  }

  // An argument can be null, but the signature of inject does not say so.
  @SuppressWarnings("NullAway")
  private static Object[] args(@Nullable Object... args) {
    return args;
  }

  @DataProvider
  public static Object[][] injectableTypes() {
    return new Object[][] {
      {"context", InjectableParameter.ITEST_CONTEXT},
      {"contextClass", InjectableParameter.ITEST_CONTEXT},
      {"subContext", InjectableParameter.ITEST_CONTEXT},
      {"result", InjectableParameter.ITEST_RESULT},
      {"xmlTest", InjectableParameter.XML_TEST},
      {"subXmlTest", InjectableParameter.XML_TEST},
      {"method", InjectableParameter.CURRENT_TEST_METHOD},
    };
  }

  @Test(dataProvider = "injectableTypes")
  public void filterLeavesOutAnInjectableTypeOnlyForItsOwnKind(
      String method, InjectableParameter kind) {
    Parameter[] parameters = parametersOf(method);
    assertThat(filter(parameters, EnumSet.of(kind))).isEmpty();
    assertThat(filter(parameters, ALL_INJECTS)).isEmpty();
    assertThat(filter(parameters, EnumSet.complementOf(EnumSet.of(kind))))
        .containsExactly(parameters);
  }

  @DataProvider
  public static Object[][] otherTypes() {
    return new Object[][] {
      // The type must list the interface itself. An inherited one does not count.
      {"subSubContext"},
      {"inheritedContext"},
      {"executable"},
      {"constructor"},
      {"xmlSuite"},
      {"object"},
      {"number"},
      {"contextNotInjected"},
      {"resultNotInjected"},
      {"xmlTestNotInjected"},
      {"methodNotInjected"},
    };
  }

  @Test(dataProvider = "otherTypes")
  public void filterKeepsAParameterThatTestNGDoesNotInject(String method) {
    Parameter[] parameters = parametersOf(method);
    assertThat(filter(parameters, ALL_INJECTS)).containsExactly(parameters);
  }

  @Test
  @SuppressWarnings("NullAway")
  public void aNullParameterIsNotInjected() {
    Parameter[] parameters = {null};
    assertThat(filter(parameters, ALL_INJECTS)).containsExactly(parameters);
    assertThat(inject(parameters, ALL_INJECTS, args("a"), CURRENT, null, null))
        .containsExactly("a");
  }

  @Test
  public void filterLeavesOutEachContextButOnlyTheFirstMethod() {
    Parameter[] contexts = parametersOf("twoContexts");
    assertThat(filter(contexts, ALL_INJECTS)).containsExactly(contexts[1]);
    Parameter[] methods = parametersOf("twoMethods");
    assertThat(filter(methods, ALL_INJECTS)).containsExactly(methods[1], methods[2]);
    Parameter[] second = parametersOf("secondMethodInjected");
    assertThat(filter(second, ALL_INJECTS)).containsExactly(second[0]);
  }

  @Test
  public void withoutAFilterTheArraysAreReturnedAsTheyAre() {
    Parameter[] parameters = parametersOf("mixed");
    assertThat(filter(parameters, NONE)).isSameAs(parameters);
    assertThat(filter(parameters, null)).isSameAs(parameters);
    Object[] args = {"too", "few"};
    assertThat(inject(parameters, NONE, args, CURRENT, null, null)).isSameAs(args);
    assertThat(inject(parameters, null, args, CURRENT, null, null)).isSameAs(args);
  }

  @Test
  public void injectPutsEachValueAtThePositionOfItsParameter() {
    XmlTest xmlTest = new XmlTest();
    ITestContext context = mock(ITestContext.class);
    when(context.getCurrentXmlTest()).thenReturn(xmlTest);
    ITestResult result = mock(ITestResult.class);
    Parameter[] parameters = parametersOf("mixed");
    assertThat(inject(parameters, ALL_INJECTS, args(1, "a"), CURRENT, context, result))
        .containsExactly(1, context, CURRENT, "a", xmlTest, result);
    assertThat(inject(parameters, ALL_INJECTS, args(1, null), CURRENT, null, null))
        .containsExactly(1, null, CURRENT, null, null, null);
  }

  @Test
  public void injectTakesTheOtherMethodsFromTheArguments() {
    Method other = methodOf("mixed");
    assertThat(
            inject(parametersOf("twoMethods"), ALL_INJECTS, args("a", other), CURRENT, null, null))
        .containsExactly(CURRENT, "a", other);
    assertThat(
            inject(
                parametersOf("secondMethodInjected"),
                ALL_INJECTS,
                args(other),
                CURRENT,
                null,
                null))
        .containsExactly(other, CURRENT);
  }

  @Test
  public void injectGivesAShorterResultWhenTheArgumentsRunOut() {
    ITestContext context = mock(ITestContext.class);
    assertThat(inject(parametersOf("twoContexts"), ALL_INJECTS, args(), CURRENT, context, null))
        .containsExactly(context, context);
  }

  @Test
  public void injectForAConstructorNamesItWhenArgumentsAreLeftOver() {
    ITestContext context = mock(ITestContext.class);
    Constructor<?> constructor = Built.class.getDeclaredConstructors()[0];
    Parameter[] parameters = constructor.getParameters();
    assertThat(inject(parameters, ALL_INJECTS, args(1), constructor, context, null))
        .containsExactly(context, 1);
    String previous = System.getProperty("strictParameterMatch");
    System.setProperty("strictParameterMatch", "true");
    try {
      assertThatThrownBy(
              () -> inject(parameters, ALL_INJECTS, args(1, "extra"), constructor, context, null))
          .isInstanceOf(MethodMatcherException.class)
          .hasMessageContaining("Please add the below arguments to the constructor.")
          .hasMessageContaining("Constructor: " + Built.class.getName())
          .hasMessageContaining("extra");
    } finally {
      if (previous == null) {
        System.clearProperty("strictParameterMatch");
      } else {
        System.setProperty("strictParameterMatch", previous);
      }
    }
  }
}
