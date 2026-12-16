package org.testng.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import org.testng.annotations.CustomAttribute;
import org.testng.annotations.Test;
import org.testng.internal.annotations.DefaultAnnotationTransformer;
import org.testng.internal.annotations.IAnnotationFinder;
import org.testng.internal.annotations.JDK15AnnotationFinder;
import org.testng.internal.instance.DefaultTestObjectFactory;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

/** Checks how pooled invocations and factory instances copy a test method. */
public class TestNGMethodBindTest {

  @Test
  public void cloneCopiesAttributesAndSharesTheInvocationCounter() throws Exception {
    TestNGMethod source = prototype();
    assertThat(source.getAttributes()).extracting(CustomAttribute::name).containsExactly("k");

    TestNGMethod cloned = (TestNGMethod) source.clone();
    assertCopiedMetadata(source, cloned);
    cloned.incrementCurrentInvocationCount();
    assertThat(source.getCurrentInvocationCount()).isEqualTo(1);
  }

  @Test
  public void bindCopiesAttributesAndStartsIndependentInvocationCounters() throws Exception {
    TestNGMethod source = prototype();
    source.incrementCurrentInvocationCount();
    TestNGMethod bound = source.bind(new IObject.IdentifiableObject(new MetadataSample()));
    TestNGMethod other = source.bind(new IObject.IdentifiableObject(new MetadataSample()));

    assertThat(bound.getInstance()).isNotSameAs(source.getInstance());
    assertCopiedMetadata(source, bound);
    assertCopiedMetadata(source, other);
    assertThat(other.getAttributes()).isNotSameAs(bound.getAttributes());
    assertThat(bound.getCurrentInvocationCount()).isZero();
    bound.incrementCurrentInvocationCount();
    assertThat(source.getCurrentInvocationCount()).isEqualTo(1);
    assertThat(bound.getCurrentInvocationCount()).isEqualTo(1);
    assertThat(other.getCurrentInvocationCount()).isZero();
  }

  @Test
  public void bindCopiesAttributesWhenTheRuntimeClassChanges() throws Exception {
    TestNGMethod source = prototype();
    TestNGMethod bound = source.bind(new IObject.IdentifiableObject(new SubclassSample()));
    assertCopiedMetadata(source, bound);
  }

  private static void assertCopiedMetadata(TestNGMethod source, TestNGMethod copy) {
    assertThat(copy.getPriority()).isEqualTo(4);
    assertThat(copy.getGroups()).containsExactly("kept");
    assertThat(copy.isDataDriven()).isTrue();
    assertThat(copy.getInvocationTimeOut()).isEqualTo(5000L);
    assertThat(copy.ignoreMissingDependencies()).isTrue();
    assertThat(copy.getAttributes())
        .isNotSameAs(source.getAttributes())
        .containsExactly(source.getAttributes());
  }

  private TestNGMethod prototype() throws Exception {
    XmlSuite suite = new XmlSuite();
    XmlTest xmlTest = new XmlTest(suite);
    Method method = MetadataSample.class.getDeclaredMethod("testMethod");
    return new TestNGMethod(
        objectFactory,
        method,
        annotationFinder,
        xmlTest,
        new IObject.IdentifiableObject(new MetadataSample()));
  }

  /**
   * Package-private so {@code Class.getClasses()} does not register this fixture as its own test. A
   * public nested class is executed by the suite, and {@code dataProvider = "rows"} then fails
   * because this class only exists to supply method metadata.
   */
  static class MetadataSample {

    @Test(
        priority = 4,
        groups = "kept",
        dataProvider = "rows",
        invocationTimeOut = 5000,
        ignoreMissingDependencies = true,
        attributes = {@CustomAttribute(name = "k", values = "v")})
    public void testMethod() {}
  }

  static class SubclassSample extends MetadataSample {}

  private final DefaultTestObjectFactory objectFactory = new DefaultTestObjectFactory();
  private final IAnnotationFinder annotationFinder =
      new JDK15AnnotationFinder(new DefaultAnnotationTransformer());
}
