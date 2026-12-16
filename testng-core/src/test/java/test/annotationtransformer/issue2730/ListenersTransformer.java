package test.annotationtransformer.issue2730;

import java.util.ArrayList;
import java.util.List;
import org.testng.IAnnotationTransformer;
import org.testng.annotations.IListenersAnnotation;

public class ListenersTransformer implements IAnnotationTransformer {

  private final List<Class<?>> transformedClasses = new ArrayList<>();

  @Override
  public void transform(IListenersAnnotation annotation, Class<?> testClass) {
    transformedClasses.add(testClass);
  }

  public List<Class<?>> getTransformedClasses() {
    return transformedClasses;
  }
}
