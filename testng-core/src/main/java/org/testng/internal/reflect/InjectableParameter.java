package org.testng.internal.reflect;

import java.util.EnumSet;
import java.util.Set;
import org.testng.internal.parameters.ParameterInjector;

/**
 * Kinds of parameter that TestNG fills in itself, without a value from the caller. {@link
 * ParameterInjector} does not inject a value of these kinds into a parameter with {@link
 * org.testng.annotations.NoInjection}. A resolver can still own such a parameter and give its
 * value. {@code MethodInvocationHelper} fills in the parameters of a data provider method, and it
 * does not check for {@link org.testng.annotations.NoInjection}.
 *
 * @author <a href="mailto:nitin.matrix@gmail.com">Nitin Verma</a>
 */
public enum InjectableParameter {
  /**
   * A {@link java.lang.reflect.Method} parameter. {@link ParameterInjector} injects the current
   * method only into the first one that has no {@link org.testng.annotations.NoInjection}.
   */
  CURRENT_TEST_METHOD,
  /** An {@link org.testng.ITestContext} parameter. */
  ITEST_CONTEXT,
  /** An {@link org.testng.ITestResult} parameter. */
  ITEST_RESULT,
  /** An {@link org.testng.xml.XmlTest} parameter. */
  XML_TEST;

  /** Sets of injectables, ready to use. */
  public static class Assistant {
    /** No injectable. */
    public static final Set<InjectableParameter> NONE = EnumSet.noneOf(InjectableParameter.class);

    /** All the injectables. */
    public static final Set<InjectableParameter> ALL_INJECTS =
        EnumSet.allOf(InjectableParameter.class);
  }
}
