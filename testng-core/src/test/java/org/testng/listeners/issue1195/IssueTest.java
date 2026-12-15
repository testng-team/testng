package org.testng.listeners.issue1195;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.listeners.samples.issue1195.factory.MixedListenerFactory;
import org.testng.listeners.samples.issue1195.inherited.InheritedFactoryChild;
import org.testng.listeners.samples.issue1195.nested.NestedFactoryHolderSample;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlPackage;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;
import test.SimpleBaseTest;

/**
 * GITHUB-1195. The {@code @Listeners} annotation of a class without a test method in the run adds
 * no listener, and such a class is no longer the listener factory of the run. A class whose
 * {@code @Factory} produced a method of the run stays in it, with its listener and its listener
 * factory.
 */
public class IssueTest extends SimpleBaseTest {

  private static final String SCANNED_PACKAGE = "org.testng.listeners.samples.issue1195";

  private static final String FACTORY_SCANNED_PACKAGE =
      "org.testng.listeners.samples.issue1195.factory";

  private static final String INSTANCE_INFO_SCANNED_PACKAGE =
      "org.testng.listeners.samples.issue1195.instanceinfo";

  @Test(description = "GITHUB-1195")
  public void listenersOfAClassThatTheRunLeavesOutAreNotAdded() {
    CountingInterceptor.reset();
    TestNG testng = testngWithGroups("issue1195-a");
    TestListenerAdapter adapter = new TestListenerAdapter();
    testng.addListener(adapter);
    testng.run();

    // The run leaves GroupBSample out, so its interceptor is not part of the run.
    assertThat(CountingInterceptor.invocations(InterceptorOfLeftOutClass.class)).isZero();
    // A class with a method in the run keeps its interceptor.
    assertThat(CountingInterceptor.invocations(InterceptorOfPartlyLeftOutClass.class)).isEqualTo(1);
    // The run leaves BaseSample out, but ChildSample is in the run and inherits its interceptor.
    assertThat(CountingInterceptor.invocations(InterceptorInheritedFromLeftOutBase.class))
        .isEqualTo(1);
    // A class without a test method keeps its interceptor.
    assertThat(CountingInterceptor.invocations(InterceptorOfFactoryClass.class)).isEqualTo(1);
    // The XML declares this interceptor, so no class of the run has to name it.
    assertThat(CountingInterceptor.invocations(InterceptorDeclaredInXml.class)).isEqualTo(1);
    // Only the methods of the included group ran.
    assertThat(passedMethods(adapter)).containsExactlyInAnyOrder("a", "included", "child", "made");
    assertThat(testng.getStatus()).isZero();
  }

  @Test(description = "GITHUB-1195")
  public void listenersOfAClassThatTheRunIncludesAreAdded() {
    CountingInterceptor.reset();
    TestNG testng = testngWithGroups("issue1195-a", "issue1195-b");
    testng.run();

    assertThat(CountingInterceptor.invocations(InterceptorOfLeftOutClass.class)).isEqualTo(1);
  }

  @Test(description = "GITHUB-1195")
  public void listenersOfAClassThatItsFactoryKeepsInTheRunAreAdded() {
    CountingInterceptor.reset();
    MixedListenerFactory.reset();
    XmlSuite suite = createXmlSuite("GITHUB-1195-factory");
    XmlTest test = createXmlTest(suite, "Factory");
    test.setXmlPackages(Collections.singletonList(new XmlPackage(FACTORY_SCANNED_PACKAGE)));
    test.addIncludedGroup("issue1195-a");
    TestNG testng = create(suite);
    TestListenerAdapter adapter = new TestListenerAdapter();
    testng.addListener(adapter);
    testng.run();

    // The factory of the class produced the instances whose test ran, so the class is part of
    // the run: its listener stays in the run, and the listener factory that its annotation
    // declares stays the factory of the run, creating both listeners of it.
    assertThat(CountingInterceptor.invocations(InterceptorOfMixedClass.class)).isEqualTo(1);
    assertThat(CountingInterceptor.invocations(MixedListenerFactory.class)).isEqualTo(1);
    assertThat(MixedListenerFactory.createdListeners()).isEqualTo(2);
    // The factory instance's test ran, and the test method that the run leaves out did not.
    assertThat(passedMethods(adapter)).containsExactly("produced");
    assertThat(testng.getStatus()).isZero();
  }

  @Test(description = "GITHUB-1195")
  public void listenersOfAClassThatAnIInstanceInfoFactoryKeepsInTheRunAreAdded() {
    CountingInterceptor.reset();
    MixedListenerFactory.reset();
    XmlSuite suite = createXmlSuite("GITHUB-1195-instance-info");
    XmlTest test = createXmlTest(suite, "Factory");
    test.setXmlPackages(Collections.singletonList(new XmlPackage(INSTANCE_INFO_SCANNED_PACKAGE)));
    test.addIncludedGroup("issue1195-a");
    TestNG testng = create(suite);
    TestListenerAdapter adapter = new TestListenerAdapter();
    testng.addListener(adapter);
    testng.run();

    // The factory of the class produced the instances whose test ran through the IInstanceInfo
    // return form, so the class is part of the run: its listener stays in the run, and the
    // listener factory that its annotation declares stays the factory of the run.
    assertThat(CountingInterceptor.invocations(InterceptorOfMixedClass.class)).isEqualTo(1);
    assertThat(CountingInterceptor.invocations(MixedListenerFactory.class)).isEqualTo(1);
    assertThat(MixedListenerFactory.createdListeners()).isEqualTo(2);
    // The factory instance's test ran, and the test method that the run leaves out did not.
    assertThat(passedMethods(adapter)).containsExactly("produced");
    assertThat(testng.getStatus()).isZero();
  }

  @Test(description = "GITHUB-1195")
  public void listenersOfAClassThatAnInheritedFactoryKeepsInTheRunAreAdded() {
    CountingInterceptor.reset();
    MixedListenerFactory.reset();
    XmlSuite suite = createXmlSuite("GITHUB-1195-inherited-factory");
    XmlTest test = createXmlTest(suite, "Factory");
    test.setXmlClasses(Collections.singletonList(new XmlClass(InheritedFactoryChild.class)));
    test.addIncludedGroup("issue1195-a");
    TestNG testng = create(suite);
    TestListenerAdapter adapter = new TestListenerAdapter();
    testng.addListener(adapter);
    testng.run();

    // The factory that the class inherits produced the instances whose test ran, so the class
    // that owns the factory is part of the run: its listener stays in the run, and the listener
    // factory that its annotation declares stays the factory of the run.
    assertThat(CountingInterceptor.invocations(InterceptorOfMixedClass.class)).isEqualTo(1);
    assertThat(CountingInterceptor.invocations(MixedListenerFactory.class)).isEqualTo(1);
    assertThat(MixedListenerFactory.createdListeners()).isEqualTo(2);
    // The factory instance's test ran, and the test method that the run leaves out did not.
    assertThat(passedMethods(adapter)).containsExactly("produced");
    assertThat(testng.getStatus()).isZero();
  }

  @Test(description = "GITHUB-1195")
  public void aFactoryWhoseIInstanceInfoProductDeclaresAFactoryRunsIt() {
    XmlSuite suite = createXmlSuite("GITHUB-1195-nested-factory");
    XmlTest test = createXmlTest(suite, "Factory");
    test.setXmlClasses(Collections.singletonList(new XmlClass(NestedFactoryHolderSample.class)));
    TestNG testng = create(suite);
    TestListenerAdapter adapter = new TestListenerAdapter();
    testng.addListener(adapter);
    testng.run();

    // The factory returned its instance in the IInstanceInfo form, and that instance declares
    // another factory. Discovery initializes and validates the nested factory with the instance
    // that the wrapper holds, so the nested factory creates its product, and the test of the
    // product runs.
    assertThat(passedMethods(adapter)).containsExactly("made");
    assertThat(testng.getStatus()).isZero();
  }

  /**
   * Creates a run of the scanned package that includes the given groups, and that declares one
   * interceptor in the XML.
   *
   * @param groups the groups to include.
   * @return the run.
   */
  private TestNG testngWithGroups(String... groups) {
    XmlSuite suite = createXmlSuite("GITHUB-1195");
    suite.addListener(InterceptorDeclaredInXml.class.getName());
    XmlTest test = createXmlTest(suite, "Test");
    test.setXmlPackages(Collections.singletonList(new XmlPackage(SCANNED_PACKAGE)));
    for (String group : groups) {
      test.addIncludedGroup(group);
    }
    return create(suite);
  }

  private static List<String> passedMethods(TestListenerAdapter adapter) {
    return adapter.getPassedTests().stream()
        .map(result -> result.getMethod().getMethodName())
        .collect(Collectors.toList());
  }
}
