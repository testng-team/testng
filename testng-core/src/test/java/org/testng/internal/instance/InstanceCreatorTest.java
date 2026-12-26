package org.testng.internal.instance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.Map;
import org.testng.IClass;
import org.testng.ITest;
import org.testng.ITestObjectFactory;
import org.testng.TestNGException;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.internal.annotations.DefaultAnnotationTransformer;
import org.testng.internal.annotations.IAnnotationFinder;
import org.testng.internal.annotations.JDK15AnnotationFinder;
import org.testng.internal.objects.InstanceCreator;
import org.testng.internal.samples.classhelper.issue1456.TestClassSample;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

public class InstanceCreatorTest {
  private static final String GITHUB_1456 = "GITHUB-1456";

  @Test(description = GITHUB_1456)
  public void testCreateInstance1WithOneArgStringParamForConstructor() {
    Class<TestClassSample> declaringClass = TestClassSample.class;
    Map<Class<?>, IClass> classes = new HashMap<>();
    XmlTest xmlTest = new XmlTest(new XmlSuite());
    xmlTest.setName(GITHUB_1456);
    IAnnotationFinder finder = new JDK15AnnotationFinder(new DefaultAnnotationTransformer());
    ITestObjectFactory objectFactory = new ObjectFactoryImpl();
    Object object =
        SimpleObjectDispenser.createInstance(
            declaringClass, classes, xmlTest, finder, objectFactory, false, "");
    assertThat(object).isInstanceOf(ITest.class);
    assertThat(((ITest) object).getTestName()).isEqualTo(GITHUB_1456);
  }

  @Test(description = "GITHUB-3456")
  public void aPublicClassWithAPublicConstructorIsCreated() {
    assertThat(InstanceCreator.newInstance(Creatable.class)).isInstanceOf(Creatable.class);
  }

  @DataProvider
  public Object[][] brokenClasses() {
    return new Object[][] {
      {ThrowsException.class, IllegalStateException.class},
      {ThrowsError.class, AssertionError.class},
      {FailsToInitialize.class, ExceptionInInitializerError.class},
      {PrivateConstructor.class, IllegalAccessException.class},
      {NoDefaultConstructor.class, NoSuchMethodException.class},
      {Abstract.class, InstantiationException.class},
    };
  }

  /** The cause is the exception itself, and not an {@code InvocationTargetException} around it. */
  @Test(description = "GITHUB-3456", dataProvider = "brokenClasses")
  public void theCauseTellsWhyAClassCannotBeCreated(
      Class<?> broken, Class<? extends Throwable> cause) {
    assertThatThrownBy(() -> InstanceCreator.newInstance(broken))
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining("Cannot instantiate class " + broken.getName())
        .cause()
        .isExactlyInstanceOf(cause);
  }

  public static class Creatable {}

  public static class ThrowsException {
    public ThrowsException() {
      throw new IllegalStateException("expected");
    }
  }

  public static class ThrowsError {
    public ThrowsError() {
      throw new AssertionError("expected");
    }
  }

  public static class FailsToInitialize {
    static final int VALUE = Integer.parseInt("not a number");
  }

  public static class PrivateConstructor {
    private PrivateConstructor() {}
  }

  public static class NoDefaultConstructor {
    public NoDefaultConstructor(String name) {}
  }

  public abstract static class Abstract {
    public Abstract() {}
  }
}
