package org.testng.listeners.issue1195;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.TestNGException;
import org.testng.annotations.Test;
import org.testng.listeners.issue1195lazy.samples.LazyDormantOuterSample;
import org.testng.listeners.issue1195lazy.samples.LazyInfoOuterSample;
import org.testng.listeners.samples.issue1195.factory.MixedListenerFactory;
import org.testng.listeners.samples.issue1195.inherited.InheritedFactoryChild;
import org.testng.listeners.samples.issue1195.nested.NestedFactoryHolderSample;
import org.testng.listeners.samples.issue1195.transitive.DirectOuterSample;
import org.testng.listeners.samples.issue1195.transitive.DormantOuterSample;
import org.testng.listeners.samples.issue1195.transitive.InfoOuterSample;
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

  @Test(description = "GITHUB-1195")
  public void listenersOfAClassThatATransitiveIInstanceInfoFactoryKeepsInTheRunAreAdded() {
    CountingInterceptor.reset();
    MixedListenerFactory.reset();
    XmlSuite suite = createXmlSuite("GITHUB-1195-transitive-instance-info");
    XmlTest test = createXmlTest(suite, "Factory");
    test.setXmlClasses(Collections.singletonList(new XmlClass(InfoOuterSample.class)));
    test.addIncludedGroup("issue1195-a");
    TestNG testng = create(suite);
    TestListenerAdapter adapter = new TestListenerAdapter();
    testng.addListener(adapter);
    testng.run();

    // The factory of the class returned its product in the IInstanceInfo form, and the factory
    // of that product produced the instances whose test ran. The factory data of the result
    // slot carries the provenance of the class to the factory of its product, so the class
    // stays in the run: its listener stays in the run, and the listener factory that its
    // annotation declares stays the factory of the run.
    assertThat(CountingInterceptor.invocations(InterceptorOfMixedClass.class)).isEqualTo(1);
    assertThat(CountingInterceptor.invocations(MixedListenerFactory.class)).isEqualTo(1);
    assertThat(MixedListenerFactory.createdListeners()).isEqualTo(2);
    // The test of the leaf ran, and the test method that the run leaves out did not.
    assertThat(passedMethods(adapter)).containsExactly("produced");
    assertThat(testng.getStatus()).isZero();
  }

  @Test(description = "GITHUB-1195")
  public void listenersOfAClassWhoseTransitiveFactoryContributesNoTestAreNotAdded() {
    CountingInterceptor.reset();
    XmlSuite suite = createXmlSuite("GITHUB-1195-dormant-transitive-factory");
    XmlTest test = createXmlTest(suite, "Factory");
    test.setXmlClasses(Collections.singletonList(new XmlClass(DormantOuterSample.class)));
    test.addIncludedGroup("issue1195-a");
    TestNG testng = create(suite);
    TestListenerAdapter adapter = new TestListenerAdapter();
    testng.addListener(adapter);
    testng.run();

    // No test of the whole chain is in the run: the test of the class and the test of its
    // transitive product sit in the group that the run leaves out. Provenance keeps no class
    // in the run that contributes no selected test, so the listener of the class stays out.
    assertThat(CountingInterceptor.invocations(InterceptorOfMixedClass.class)).isZero();
    // Nothing of the chain ran, so the status of the run says that it found no test.
    assertThat(passedMethods(adapter)).isEmpty();
  }

  @Test(
      description = "GITHUB-1195",
      expectedExceptions = TestNGException.class,
      expectedExceptionsMessageRegExp =
          "\\nFound a default constructor and also a Factory method when working with "
              + "org\\.testng\\.listeners\\.samples\\.issue1195\\.transitive\\."
              + "DirectMiddleSample\\. Root cause: Mismatch between instance/method classes:"
              + "\\[org\\.testng\\.internal\\.ParameterInfo\\] "
              + "\\[org\\.testng\\.listeners\\.samples\\.issue1195\\.transitive\\."
              + "DirectMiddleSample\\]")
  public void aFactoryChainThroughADirectResultRunsIntoTheRecordedMismatch() {
    XmlSuite suite = createXmlSuite("GITHUB-1195-direct-transitive-factory");
    XmlTest test = createXmlTest(suite, "Factory");
    test.setXmlClasses(Collections.singletonList(new XmlClass(DirectOuterSample.class)));
    test.addIncludedGroup("issue1195-a");
    create(suite).run();

    // The direct return form keeps the wrapper in the declaring class check of the factory of
    // the product, the way GITHUB-553 records it: a result of a factory that itself declares a
    // factory stops the discovery with the recorded mismatch. The provenance of a chain that
    // the IInstanceInfo return form carries is covered above; a chain that the direct return
    // form carries reaches the listener selection only when that recorded check moves, which
    // is a decision about GITHUB-553 and not about the provenance.
  }

  @Test(description = "GITHUB-1195")
  public void listenersOfAClassThatALazyTransitiveIInstanceInfoFactoryKeepsInTheRunAreAdded() {
    CountingInterceptor.reset();
    MixedListenerFactory.reset();
    XmlSuite suite = createXmlSuite("GITHUB-1195-lazy-transitive-instance-info");
    XmlTest test = createXmlTest(suite, "Factory");
    test.setXmlClasses(Collections.singletonList(new XmlClass(LazyInfoOuterSample.class)));
    test.addIncludedGroup("issue1195-a");
    TestNG testng = create(suite);
    TestListenerAdapter adapter = new TestListenerAdapter();
    testng.addListener(adapter);
    testng.run();

    // The factory of the class returned its product in the IInstanceInfo form, and the lazy
    // constructor factory of that product created the instances whose test ran, although they
    // did not exist at discovery. The provenance of the class reaches the lazy factory of its
    // product as well, so the listener of the class is registered once, and the listener
    // factory that its annotation declares stays the factory of the run.
    assertThat(CountingInterceptor.invocations(InterceptorOfMixedClass.class)).isEqualTo(1);
    assertThat(CountingInterceptor.invocations(MixedListenerFactory.class)).isEqualTo(1);
    assertThat(MixedListenerFactory.createdListeners()).isEqualTo(2);
    assertThat(testng.getStatus()).isZero();
  }

  @Test(description = "GITHUB-1195")
  public void aLazyTransitiveFactoryThatContributesNoTestRegistersNoListener() {
    CountingInterceptor.reset();
    XmlSuite suite = createXmlSuite("GITHUB-1195-lazy-dormant-transitive-factory");
    XmlTest test = createXmlTest(suite, "Factory");
    test.setXmlClasses(Collections.singletonList(new XmlClass(LazyDormantOuterSample.class)));
    test.addIncludedGroup("issue1195-a");
    TestNG testng = create(suite);
    TestListenerAdapter adapter = new TestListenerAdapter();
    testng.addListener(adapter);
    testng.run();

    // No test of the whole chain is in the run: the test of the class and the test that the
    // lazy factory of its product creates sit in the group that the run leaves out. The
    // dormant transitive factory registers no listener, so the interceptor of the class is
    // never called.
    assertThat(CountingInterceptor.invocations(InterceptorOfMixedClass.class)).isZero();
    assertThat(passedMethods(adapter)).isEmpty();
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
