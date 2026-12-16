package test.annotationtransformer.issue2730;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import org.testng.IAnnotationTransformer;
import org.testng.annotations.ITestAnnotation;

/**
 * Adds one invocation each time it sees a class-level @Test, so a second call shows up as a run.
 */
public class InvocationCountTransformer implements IAnnotationTransformer {

  @Override
  public void transform(
      ITestAnnotation annotation, Class testClass, Constructor testConstructor, Method testMethod) {
    if (testClass != null) {
      annotation.setInvocationCount(annotation.getInvocationCount() + 1);
    }
  }
}
