package test.annotationtransformer.issue2868;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import org.testng.IAnnotationTransformer;
import org.testng.annotations.IConfigurationAnnotation;

/**
 * Disables a configuration method at its first transformation and records every configuration
 * transformation that carries a method. An inherited configuration method that the class scan and
 * the later configuration read serve from one transformed entry is transformed exactly once, so the
 * answer that disabled it decides the run. Two entries answer twice, and the second answer, which
 * is not the disabled one, lets the method run.
 */
public class FirstCallbackDisablingTransformer implements IAnnotationTransformer {

  private final List<Method> methodCalls = new ArrayList<>();

  public List<Method> getMethodCalls() {
    return methodCalls;
  }

  @Override
  public void transform(
      IConfigurationAnnotation annotation,
      Class testClass,
      Constructor testConstructor,
      Method testMethod) {
    if (testMethod != null) {
      methodCalls.add(testMethod);
      if (methodCalls.size() == 1) {
        annotation.setEnabled(false);
      }
    }
  }
}
