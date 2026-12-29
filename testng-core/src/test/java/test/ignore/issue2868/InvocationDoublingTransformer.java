package test.ignore.issue2868;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import org.testng.annotations.ITestAnnotation;
import org.testng.internal.annotations.IAnnotationTransformer;

/**
 * Doubles the invocation count at the first test transformation and records the class of every test
 * transformation. Discovery and the later binding share one transformed entry when both read the
 * annotation for the class that runs the method, so this transformer answers once and the doubled
 * count decides the run. A second entry answers again without the doubled count, and the method
 * then keeps the default single invocation.
 */
public class InvocationDoublingTransformer implements IAnnotationTransformer {

  private final List<Class<?>> occurringClasses = new ArrayList<>();

  public List<Class<?>> getOccurringClasses() {
    return occurringClasses;
  }

  @Override
  public void transform(
      ITestAnnotation annotation,
      Class testClass,
      Constructor testConstructor,
      Method testMethod,
      Class<?> occurringClazz) {
    if (testMethod != null) {
      occurringClasses.add(occurringClazz);
      if (occurringClasses.size() == 1) {
        annotation.setInvocationCount(2);
      }
    }
  }
}
