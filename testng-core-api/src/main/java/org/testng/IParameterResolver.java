package org.testng;

import java.lang.reflect.Parameter;
import org.jspecify.annotations.Nullable;

/**
 * Supplies the value of a test method parameter that TestNG does not know how to fill in.
 *
 * <p>You can register a resolver with the {@code @Listeners} annotation, the {@code <listeners>}
 * tag of the suite file, {@code TestNG.addListener}, or {@link java.util.ServiceLoader}.
 *
 * <p>A parameter that a resolver claims takes no value from the data provider. The row of the data
 * provider gives the values of the other parameters only. TestNG puts the resolved value at the
 * place of the parameter just before it calls the test method. A test method with no data provider
 * works the same way.
 *
 * <h2>Without a data provider</h2>
 *
 * <pre>
 * public final class MyResolver implements IParameterResolver {
 *
 *   &#64;Override
 *   public boolean supportsParameter(Parameter parameter, ITestNGMethod method,
 *       ITestContext context) {
 *     return parameter.isAnnotationPresent(MyAnnotation.class);
 *   }
 *
 *   &#64;Override
 *   public Object resolveParameter(Parameter parameter, ITestNGMethod method,
 *       ITestContext context) {
 *     return new MyObject();
 *   }
 * }
 * </pre>
 *
 * <pre>
 * &#64;Test
 * void example(&#64;MyAnnotation MyObject object) {
 *   // object was supplied by MyResolver
 * }
 * </pre>
 *
 * <h2>With a data provider</h2>
 *
 * <pre>
 * &#64;DataProvider(name = "rows")
 * public Object[][] dp() {
 *   return new Object[][] {{"value", 42}};
 * }
 *
 * &#64;Test(dataProvider = "rows")
 * void example(String a, &#64;MyAnnotation MyObject object, int b) {
 *   // a == "value", object came from MyResolver, b == 42
 * }
 * </pre>
 *
 * <h2>Rules</h2>
 *
 * <ul>
 *   <li><b>TestNG fills in its own parameters first.</b> TestNG does not ask a resolver about a
 *       parameter that it fills in itself. These are the first {@link java.lang.reflect.Method}
 *       parameter, each {@link ITestContext}, {@link ITestResult} and {@link
 *       org.testng.xml.XmlTest} parameter, and an {@code Object[]} parameter. TestNG does ask about
 *       a second {@code Method} parameter, and about a parameter with {@link
 *       org.testng.annotations.NoInjection}, before it gives them a value of the data provider.
 *   <li><b>One resolver for each parameter.</b> When more than one enabled resolver claims the same
 *       parameter, TestNG fails the method with a {@link TestNGException}. The message names the
 *       test method, the parameter and each resolver that claims it. TestNG does not choose one by
 *       the order of the resolvers.
 *   <li><b>TestNG does not change a parameter that no resolver claims.</b> The usual rules of
 *       TestNG and of the data provider apply to it, with the usual error messages.
 *   <li><b>TestNG reports the failures of a resolver.</b> When either method throws, TestNG reports
 *       a {@link TestNGException}. It names the resolver, the test method and the parameter, and it
 *       keeps the exception of the resolver as its cause.
 *   <li><b>TestNG checks the resolved value.</b> The value must fit the type of the parameter, with
 *       the usual boxing and widening. {@code null} fits a reference type, but not a primitive
 *       type. TestNG reports a value that does not fit with an error message of its own, not with
 *       an {@code IllegalArgumentException} from reflection.
 * </ul>
 *
 * <h2>When TestNG calls the resolver</h2>
 *
 * <p>TestNG calls {@link #supportsParameter} while it builds the arguments of an invocation. It can
 * call it more than once for the same invocation. So the method must give the same answer each
 * time, and must have no side effects.
 *
 * <p>TestNG calls {@link #resolveParameter} once for each claimed parameter of each invocation,
 * just before the test method runs. So it calls it once for each row of the data provider. It calls
 * it again for each retry, also when the row is cached. A resolver can create the state of each
 * invocation there.
 *
 * <p>A resolver that is registered on a suite applies to each {@code <test>} of that suite. The
 * other data provider listeners have the same scope.
 *
 * <p>Resolvers apply to {@code @Test} methods only. TestNG does not resolve the parameters of
 * constructors, {@code @Factory} methods and configuration methods.
 *
 * @since 7.13.0
 */
public interface IParameterResolver extends ITestNGListener {

  /**
   * Tells if this resolver supplies the value of a parameter.
   *
   * @param parameter the parameter. TestNG never asks about a parameter that it fills in itself.
   * @param method the test method that declares the parameter.
   * @param context the test context of the method.
   * @return {@code true} when this resolver supplies the value. Then the parameter takes no value
   *     from the data provider.
   */
  boolean supportsParameter(Parameter parameter, ITestNGMethod method, ITestContext context);

  /**
   * Returns the value of a parameter that this resolver claimed with {@link #supportsParameter}.
   * TestNG calls it once for each invocation.
   *
   * @param parameter the parameter.
   * @param method the test method that declares the parameter.
   * @param context the test context of the method.
   * @return the value that TestNG passes to the test method. It can be {@code null} for a parameter
   *     of a reference type.
   */
  @Nullable
  Object resolveParameter(Parameter parameter, ITestNGMethod method, ITestContext context);
}
