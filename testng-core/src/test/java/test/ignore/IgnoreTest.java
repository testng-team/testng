package test.ignore;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.testng.ITestNGMethod;
import org.testng.ITestObjectFactory;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.ITestAnnotation;
import org.testng.annotations.Ignore;
import org.testng.annotations.Test;
import org.testng.internal.TestNGMethod;
import org.testng.internal.annotations.DefaultAnnotationTransformer;
import org.testng.internal.annotations.IAnnotationFinder;
import org.testng.internal.annotations.IgnoreListener;
import org.testng.internal.annotations.JDK15AnnotationFinder;
import org.testng.internal.collections.Pair;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;
import test.InvokedMethodListener;
import test.InvokedMethodNameListener;
import test.SimpleBaseTest;
import test.ignore.ignorePackage.IgnorePackageSample;
import test.ignore.ignorePackage.subPackage.SubPackageSample;
import test.ignore.issue2396.FirstTest;
import test.ignore.issue2613.LocalClassListener;
import test.ignore.issue2613.SampleTestClassWithEnabledDisabledIgnoredTestMethods;
import test.ignore.issue2613.SampleTestClassWithEnabledIgnoredTestMethods;
import test.ignore.issue2868.IgnoredSiblingOneSample;
import test.ignore.issue2868.IgnoredSiblingTwoSample;
import test.ignore.issue2868.InvocationDoublingTransformer;
import test.ignore.issue2868.LazyChildSample;
import test.ignore.issue2868.LazyOtherChildSample;
import test.ignore.issue2868.LazyParentSample;
import test.ignore.issue2868.RunnerSiblingOneSample;
import test.ignore.issue2868.RunnerSiblingTwoSample;
import test.ignore.issue2868.SharedParentSample;
import test.ignore.issue2868.SiblingMetadataTransformer;

public class IgnoreTest extends SimpleBaseTest {

  @Ignore("paused")
  public static class Paused {
    @Test(description = "fetch")
    public void fetch() {}

    @Ignore("manual")
    @Test(description = "send")
    public void send() {}
  }

  public static class InheritsIgnore extends Paused {}

  @Ignore("paused")
  public static class AlsoPaused extends Paused {}

  @DataProvider
  public Object[][] ignoreReasons() {
    return new Object[][] {
      {Paused.class, "paused: fetch", "paused: manual: send"},
      {InheritsIgnore.class, "paused: fetch", "paused: manual: send"},
      {AlsoPaused.class, "paused: paused: fetch", "paused: paused: manual: send"},
      {IgnorePackageSample.class, "package", "package"}
    };
  }

  @Test(description = "GITHUB-3729", dataProvider = "ignoreReasons")
  public void each_ignore_annotation_contributes_its_reason_once(
      Class<?> sample, String first, String second) {
    TestNG tng = create(sample);
    TestListenerAdapter listener = new TestListenerAdapter();
    tng.addListener(listener);
    tng.run();

    assertThat(listener.getTestContexts().get(0).getExcludedMethods())
        .extracting(ITestNGMethod::getDescription)
        .containsExactlyInAnyOrder(first, second);
  }

  @Test
  public void ignore_class_should_not_run_tests() {
    InvokedMethodListener listener = runTest(IgnoreClassSample.class);
    assertThat(listener.getInvokedMethods()).isEmpty();
  }

  @Test
  public void ignore_class_with_inheritance_should_not_run_tests() {
    InvokedMethodListener listener = runTest(ChildSample.class);
    assertThat(listener.getInvokedMethods()).isEmpty();
  }

  @Test(description = "GITHUB-3138")
  public void ignore_class_should_not_ignore_nested_class() {
    InvokedMethodListener listener =
        runTest(IgnoreClassWithNestedSample.class, IgnoreClassWithNestedSample.Nested.class);
    assertThat(listener.getInvokedMethods()).containsExactly("nestedTest");
  }

  @Test
  public void ignore_test_should_not_run_test() {
    InvokedMethodListener listener = runTest(IgnoreTestSample.class);
    assertThat(listener.getInvokedMethods()).containsExactly("test");
  }

  @Test
  public void ignore_package_should_not_run_test() {
    InvokedMethodListener listener = runTest(IgnorePackageSample.class, SubPackageSample.class);
    assertThat(listener.getInvokedMethods()).isEmpty();
  }

  @Test(description = "GITHUB-1709")
  public void test_parent_class_tests_ignored_when_ignored_at_child() {
    InvokedMethodListener listener = runTest(ChildClassTestSample.class);
    assertThat(listener.getInvokedMethods()).isEmpty();
  }

  @Test(description = "GITHUB-2868", dataProvider = "siblingOrders")
  public void class_ignore_on_one_sibling_leaves_the_other_sibling_untouched(
      Class<?> first, Class<?> second, Class<?> runner) {
    InvokedMethodNameListener listener = run(first, second);
    // Only an instance of the non-ignored sibling may invoke the inherited test method. The
    // inherited method belongs to the shared parent, so the instances are what tell the
    // siblings apart.
    assertThat(listener.getTestInstances()).extracting(Object::getClass).containsExactly(runner);
  }

  @DataProvider
  public Object[][] siblingOrders() {
    return new Object[][] {
      // The class carrying @Ignore is handed to TestNG first.
      {IgnoredSiblingOneSample.class, RunnerSiblingOneSample.class, RunnerSiblingOneSample.class},
      // The class carrying @Ignore is handed to TestNG second.
      {RunnerSiblingTwoSample.class, IgnoredSiblingTwoSample.class, RunnerSiblingTwoSample.class}
    };
  }

  @Test(description = "GITHUB-2868")
  public void the_transformer_answers_once_per_running_sibling_for_an_inherited_method()
      throws Exception {
    SiblingCountingTransformer transformer = new SiblingCountingTransformer();
    TestNG tng = create(IgnoredSiblingOneSample.class, RunnerSiblingOneSample.class);
    InvokedMethodNameListener listener = new InvokedMethodNameListener();
    tng.addListener(listener);
    tng.addListener(transformer);
    tng.run();

    // The inherited method is transformed once per class that runs it, with that class as the
    // context. The declaring parent runs nothing, so no answer carries its class.
    assertThat(transformer.traces).isEmpty();
    assertThat(transformer.inheritedContexts())
        .containsExactlyInAnyOrder(IgnoredSiblingOneSample.class, RunnerSiblingOneSample.class);
    // The per-sibling answers still decide the run: only the non-ignored sibling runs.
    assertThat(listener.getTestInstances())
        .extracting(Object::getClass)
        .containsExactly(RunnerSiblingOneSample.class);
  }

  @Test(description = "GITHUB-2868")
  public void binding_a_lazy_inherited_method_keeps_the_running_class() {
    InvocationDoublingTransformer transformer = new InvocationDoublingTransformer();
    TestNG tng = create(LazyChildSample.class);
    InvokedMethodNameListener listener = new InvokedMethodNameListener();
    tng.addListener(listener);
    tng.addListener(transformer);
    tng.run();

    // The scan reads the inherited method for the class that the lazy factory creates, and the
    // binding reads it again while no instance exists yet. Both reads answer for the child, so the
    // transformer answers once and the doubled count reaches the run.
    assertThat(transformer.getOccurringClasses()).containsExactly(LazyChildSample.class);
    assertThat(listener.getSucceedMethodNames()).containsExactly("inherited", "inherited");
  }

  @Test(description = "GITHUB-2868")
  public void cloning_a_bound_inherited_method_keeps_the_running_class() throws Exception {
    IAnnotationFinder finder = new JDK15AnnotationFinder(new DefaultAnnotationTransformer());
    Method inherited = LazyParentSample.class.getMethod("inherited");
    TestNGMethod bound =
        TestNGMethod.forRunningClass(
            new ITestObjectFactory() {},
            inherited,
            finder,
            new XmlTest(new XmlSuite()),
            LazyChildSample.class);

    // A copy runs an invocation on its own: the pooled invocations of a method each run on a
    // clone. The clone of a method whose lazy @Factory product does not exist yet has no
    // instance either, so the running class stays the only annotation context the clone has,
    // and the clone must answer for the class that runs the method just like the bound copy.
    assertThat(bound.runningClass()).isEqualTo(LazyChildSample.class);
    assertThat(bound.clone().runningClass()).isEqualTo(LazyChildSample.class);
  }

  @Test(description = "GITHUB-2868")
  public void clones_of_a_transformed_lazy_product_keep_the_running_class_of_their_sibling()
      throws Exception {
    SiblingMetadataTransformer transformer = new SiblingMetadataTransformer();
    JDK15AnnotationFinder finder = new JDK15AnnotationFinder(transformer);
    Method inherited = LazyParentSample.class.getMethod("inherited");
    XmlTest xmlTest = new XmlTest(new XmlSuite());

    // Binding reads the inherited method once per sibling, and the class-level transformer
    // gives each sibling its own metadata: the first sibling runs doubled on a pool, the
    // second keeps the defaults of the method with its own group.
    TestNGMethod boundForFirstChild =
        TestNGMethod.forRunningClass(
            new ITestObjectFactory() {}, inherited, finder, xmlTest, LazyChildSample.class);
    TestNGMethod boundForSecondChild =
        TestNGMethod.forRunningClass(
            new ITestObjectFactory() {}, inherited, finder, xmlTest, LazyOtherChildSample.class);
    assertThat(transformer.getTransformedClasses())
        .containsExactlyInAnyOrder(LazyChildSample.class, LazyOtherChildSample.class);
    assertThat(boundForFirstChild.getInvocationCount()).isEqualTo(2);
    assertThat(boundForFirstChild.getThreadPoolSize()).isEqualTo(2);
    assertThat(boundForFirstChild.getGroups()).containsExactly("first-sibling");
    assertThat(boundForSecondChild.getInvocationCount()).isEqualTo(1);
    assertThat(boundForSecondChild.getGroups()).containsExactly("second-sibling");

    // A pooled invocation runs on a copy that the copy constructor made, and the copy has no
    // instance of its lazy @Factory product either, so the runtime class stays the one
    // context the copy has: each copy answers for its own sibling and carries the metadata
    // of that sibling, which does not leak from one sibling to the other.
    TestNGMethod copyForFirstChild = (TestNGMethod) boundForFirstChild.clone();
    TestNGMethod copyForSecondChild = (TestNGMethod) boundForSecondChild.clone();
    assertThat(copyForFirstChild.runningClass()).isEqualTo(LazyChildSample.class);
    assertThat(copyForSecondChild.runningClass()).isEqualTo(LazyOtherChildSample.class);
    assertThat(copyForFirstChild.getInvocationCount()).isEqualTo(2);
    assertThat(copyForFirstChild.getThreadPoolSize()).isEqualTo(2);
    assertThat(copyForFirstChild.getGroups()).containsExactly("first-sibling");
    assertThat(copyForSecondChild.getInvocationCount()).isEqualTo(1);
    assertThat(copyForSecondChild.getGroups()).containsExactly("second-sibling");

    // In the run, the doubled sibling runs its invocations on a pool of copies while the
    // second sibling runs once: the metadata of the two siblings stays apart end to end.
    SiblingMetadataTransformer runTransformer = new SiblingMetadataTransformer();
    TestNG tng = create(LazyChildSample.class, LazyOtherChildSample.class);
    InvokedMethodNameListener listener = new InvokedMethodNameListener();
    tng.addListener(listener);
    tng.addListener(runTransformer);
    tng.run();
    assertThat(runTransformer.getTransformedClasses())
        .containsExactlyInAnyOrder(LazyChildSample.class, LazyOtherChildSample.class);
    assertThat(listener.getSucceedMethodNames())
        .containsExactlyInAnyOrder("inherited", "inherited", "inherited");
  }
  /** Applies {@code @Ignore} like the default transformer and records what it was handed. */
  static final class SiblingCountingTransformer extends IgnoreListener {

    private final List<Pair<Method, Class<?>>> calls = new ArrayList<>();

    List<Class<?>> inheritedContexts() throws Exception {
      Method inherited = SharedParentSample.class.getDeclaredMethod("inherited");
      return calls.stream()
          .filter(call -> call.first().equals(inherited))
          .map(Pair::second)
          .collect(Collectors.toList());
    }

    final List<String> traces = new ArrayList<>();

    @Override
    public void transform(
        ITestAnnotation annotation,
        Class testClass,
        Constructor tc,
        Method testMethod,
        Class<?> clazz) {
      super.transform(annotation, testClass, tc, testMethod, clazz);
      if (testMethod != null) {
        if (SharedParentSample.class.equals(clazz)) {
          StringWriter sw = new StringWriter();
          new Exception("trace").printStackTrace(new PrintWriter(sw));
          traces.add(sw.toString());
        }
        calls.add(new Pair<>(testMethod, clazz));
      }
    }
  }

  @Test(description = "GITHUB-2396")
  public void test_ignore_happens_for_class_level_methods() {
    InvokedMethodListener listener = runTest(FirstTest.class);
    assertThat(listener.getInvokedMethods()).containsExactly("testShouldBeInvoked");
  }

  @Test(description = "GITHUB-2613", dataProvider = "getTestData")
  public void test_ignored_test_methods_are_retrieved_in_mixed_test_class(
      Class<?> cls, String[] expected) {
    TestNG tng = create(cls);
    LocalClassListener listener = new LocalClassListener();
    tng.addListener(listener);
    tng.run();
    assertThat(listener.getMethods()).containsExactlyInAnyOrder(expected);
  }

  @DataProvider(name = "getTestData")
  public Object[][] getTestData() {
    return new Object[][] {
      {
        SampleTestClassWithEnabledDisabledIgnoredTestMethods.class,
        new String[] {"enabledTest", "disabledTest", "ignoredTest"}
      },
      {
        SampleTestClassWithEnabledIgnoredTestMethods.class,
        new String[] {"enabledTest", "ignoredTest"}
      }
    };
  }

  private static InvokedMethodListener runTest(Class<?>... classes) {
    TestNG tng = create(classes);
    InvokedMethodListener listener = new InvokedMethodListener();
    tng.addListener(listener);
    tng.run();
    return listener;
  }
}
