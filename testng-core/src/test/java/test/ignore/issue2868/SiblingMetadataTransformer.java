package test.ignore.issue2868;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import org.testng.annotations.ITestAnnotation;
import org.testng.internal.annotations.IAnnotationTransformer;

/**
 * A class-level transformer that gives every sibling of the shared parent its own metadata:
 * the first sibling runs doubled on a pool of two threads and carries its own group, the
 * second keeps the defaults of the method with another group. The class of every
 * transformation is recorded.
 */
public class SiblingMetadataTransformer implements IAnnotationTransformer {

  private final List<Class<?>> transformedClasses = new ArrayList<>();

  public List<Class<?>> getTransformedClasses() {
    return transformedClasses;
  }

  @Override
  public void transform(
      ITestAnnotation annotation,
      Class testClass,
      Constructor testConstructor,
      Method testMethod,
      Class<?> occurringClazz) {
    if (testMethod == null) {
      return;
    }
    if (LazyChildSample.class.equals(occurringClazz)) {
      transformedClasses.add(occurringClazz);
      annotation.setInvocationCount(2);
      annotation.setThreadPoolSize(2);
      annotation.setGroups(new String[] {"first-sibling"});
    } else if (LazyOtherChildSample.class.equals(occurringClazz)) {
      transformedClasses.add(occurringClazz);
      annotation.setGroups(new String[] {"second-sibling"});
    }
  }
}

