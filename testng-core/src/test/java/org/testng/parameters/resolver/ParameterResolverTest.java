package org.testng.parameters.resolver;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.testng.ITestContext;
import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.TestNGException;
import org.testng.annotations.Test;
import org.testng.internal.parameters.MethodMatcherException;
import org.testng.parameters.samples.resolver.ArrayBeforeResolvedSample;
import org.testng.parameters.samples.resolver.CompetingParameterResolver;
import org.testng.parameters.samples.resolver.ConfigurableParameterResolver;
import org.testng.parameters.samples.resolver.CountingParameterResolver;
import org.testng.parameters.samples.resolver.CustomObject;
import org.testng.parameters.samples.resolver.FailsOnSecondResolutionResolver;
import org.testng.parameters.samples.resolver.GreetingService;
import org.testng.parameters.samples.resolver.GuiceParameterResolver;
import org.testng.parameters.samples.resolver.GuiceResolverModule;
import org.testng.parameters.samples.resolver.GuiceSample;
import org.testng.parameters.samples.resolver.ListenersAnnotationSample;
import org.testng.parameters.samples.resolver.MethodAnsweringResolver;
import org.testng.parameters.samples.resolver.MultipleResolvedParametersSample;
import org.testng.parameters.samples.resolver.NativeInjectionSample;
import org.testng.parameters.samples.resolver.NoDataProviderSample;
import org.testng.parameters.samples.resolver.NoInjectionClaimedSample;
import org.testng.parameters.samples.resolver.NoInjectionSample;
import org.testng.parameters.samples.resolver.ObjectArrayAfterResolvedSample;
import org.testng.parameters.samples.resolver.ObjectArrayClaimedSample;
import org.testng.parameters.samples.resolver.ObjectArrayControlSample;
import org.testng.parameters.samples.resolver.OptionalOnResolvedParameterSample;
import org.testng.parameters.samples.resolver.ParallelBadRowSample;
import org.testng.parameters.samples.resolver.ParallelDataProviderSample;
import org.testng.parameters.samples.resolver.ParameterRecorder;
import org.testng.parameters.samples.resolver.ResolvedAfterDataProviderSample;
import org.testng.parameters.samples.resolver.ResolvedBeforeDataProviderSample;
import org.testng.parameters.samples.resolver.ResolvedBetweenDataProviderValuesSample;
import org.testng.parameters.samples.resolver.RetriedWithCachedRowSample;
import org.testng.parameters.samples.resolver.RetryRereadingItsRowSample;
import org.testng.parameters.samples.resolver.RetryRowShrinksSample;
import org.testng.parameters.samples.resolver.RetryThenConfigFailureSample;
import org.testng.parameters.samples.resolver.RetryWithBlankedRowSample;
import org.testng.parameters.samples.resolver.RetryWithCachedRowAndFailingResolverSample;
import org.testng.parameters.samples.resolver.RetryWithFailingDataProviderSample;
import org.testng.parameters.samples.resolver.RetryWithFailingResolverSample;
import org.testng.parameters.samples.resolver.RowDroppingInterceptor;
import org.testng.parameters.samples.resolver.SampleParameterResolver;
import org.testng.parameters.samples.resolver.SampleRun;
import org.testng.parameters.samples.resolver.SecondMethodParameterSample;
import org.testng.parameters.samples.resolver.SequentialBadRowSample;
import org.testng.parameters.samples.resolver.SequentialResolverFailureSample;
import org.testng.parameters.samples.resolver.SkippedDataDrivenSample;
import org.testng.parameters.samples.resolver.ThreadRecordingResolver;
import org.testng.parameters.samples.resolver.TooManyDataProviderValuesSample;
import org.testng.parameters.samples.resolver.UnrenderableValue;
import org.testng.parameters.samples.resolver.UnsupportedParameterSample;
import org.testng.parameters.samples.resolver.VarargsSample;
import org.testng.parameters.samples.resolver.XmlParametersSample;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;
import test.SimpleBaseTest;

public class ParameterResolverTest extends SimpleBaseTest {

  @Test(
      description =
          "GITHUB-1164: a resolver supplies a parameter of a method with no data provider")
  public void resolvesWithoutDataProvider() {
    SampleRun run = SampleRun.of(NoDataProviderSample.class, new SampleParameterResolver());
    assertThat(run.failureMessages()).isEmpty();

    Object[] parameters = ParameterRecorder.onlyInvocationOf("test");
    assertThat(parameters).hasSize(1);
    assertThat(parameters[0]).isInstanceOf(CustomObject.class);
  }

  @Test(description = "GITHUB-1164: a resolved parameter does not consume a data provider value")
  public void resolvedParameterBeforeDataProviderValue() {
    SampleRun run =
        SampleRun.of(ResolvedBeforeDataProviderSample.class, new SampleParameterResolver());
    assertThat(run.failureMessages()).isEmpty();

    Object[] parameters = ParameterRecorder.onlyInvocationOf("test");
    assertThat(parameters).hasSize(2);
    assertThat(parameters[0]).isInstanceOf(CustomObject.class);
    assertThat(parameters[1]).isEqualTo("value");
  }

  @Test(description = "GITHUB-1164: the resolved parameter keeps its declared position")
  public void resolvedParameterAfterDataProviderValue() {
    SampleRun run =
        SampleRun.of(ResolvedAfterDataProviderSample.class, new SampleParameterResolver());
    assertThat(run.failureMessages()).isEmpty();

    Object[] parameters = ParameterRecorder.onlyInvocationOf("test");
    assertThat(parameters).hasSize(2);
    assertThat(parameters[0]).isEqualTo("value");
    assertThat(parameters[1]).isInstanceOf(CustomObject.class);
  }

  @Test(description = "GITHUB-1164: a resolved parameter can sit between two data provider values")
  public void resolvedParameterBetweenDataProviderValues() {
    SampleRun run =
        SampleRun.of(ResolvedBetweenDataProviderValuesSample.class, new SampleParameterResolver());
    assertThat(run.failureMessages()).isEmpty();

    Object[] parameters = ParameterRecorder.onlyInvocationOf("test");
    assertThat(parameters).hasSize(3);
    assertThat(parameters[0]).isEqualTo("value");
    assertThat(parameters[1]).isInstanceOf(CustomObject.class);
    assertThat(parameters[2]).isEqualTo(42);
  }

  @Test(description = "GITHUB-1164: one resolver can own several parameters of the same method")
  public void severalResolvedParameters() {
    SampleRun run =
        SampleRun.of(MultipleResolvedParametersSample.class, new SampleParameterResolver());
    assertThat(run.failureMessages()).isEmpty();

    Object[] parameters = ParameterRecorder.onlyInvocationOf("test");
    assertThat(parameters).hasSize(3);
    assertThat(parameters[0]).isInstanceOf(CustomObject.class);
    assertThat(parameters[1]).isEqualTo("value");
    assertThat(parameters[2]).isInstanceOf(CustomObject.class);
  }

  @Test(description = "GITHUB-1164: a resolver coexists with native injection and a data provider")
  public void resolverCoexistsWithNativeInjection() {
    SampleRun run = SampleRun.of(NativeInjectionSample.class, new SampleParameterResolver());
    assertThat(run.failureMessages()).isEmpty();

    Object[] parameters = ParameterRecorder.onlyInvocationOf("test");
    assertThat(parameters).hasSize(4);
    assertThat(parameters[0]).isInstanceOf(Method.class);
    assertThat(((Method) parameters[0]).getName()).isEqualTo("test");
    assertThat(parameters[1]).isInstanceOf(CustomObject.class);
    assertThat(parameters[2]).isEqualTo("value");
    assertThat(parameters[3]).isInstanceOf(ITestContext.class);
  }

  @Test(description = "GITHUB-1164: null is a legal value for a reference typed parameter")
  public void resolverMayAnswerNull() {
    SampleRun run =
        SampleRun.of(
            NoDataProviderSample.class, ConfigurableParameterResolver.answering(p -> null));
    assertThat(run.failureMessages()).isEmpty();

    Object[] parameters = ParameterRecorder.onlyInvocationOf("test");
    assertThat(parameters).hasSize(1);
    assertThat(parameters[0]).isNull();
  }

  @Test(description = "GITHUB-1164: a value the parameter cannot take is a TestNG diagnostic")
  public void incompatibleResolvedValueIsReported() {
    SampleRun run =
        SampleRun.of(
            NoDataProviderSample.class,
            ConfigurableParameterResolver.answering(p -> "not a CustomObject"));

    assertThat(run.failureMessages()).hasSize(1);
    assertThat(run.failureMessages().get(0))
        .contains(ConfigurableParameterResolver.class.getName())
        .contains("resolved parameter 0")
        .contains(CustomObject.class.getName())
        .contains("java.lang.String")
        .contains("not assignable to");
  }

  @Test(description = "GITHUB-1164: two resolvers claiming one parameter is an error, not a race")
  public void competingResolversFailFast() {
    SampleRun run =
        SampleRun.of(
            NoDataProviderSample.class,
            new SampleParameterResolver(),
            new CompetingParameterResolver());

    assertThat(run.failureMessages()).hasSize(1);
    assertThat(run.failureMessages().get(0))
        .contains("More than one IParameterResolver claims")
        .contains("parameter 0")
        .contains(CustomObject.class.getName())
        .contains(SampleParameterResolver.class.getName())
        .contains(CompetingParameterResolver.class.getName())
        .contains(NoDataProviderSample.class.getName() + ".test");
  }

  @Test(description = "GITHUB-1164: a resolver throwing from supportsParameter keeps its cause")
  public void supportsParameterFailurePropagates() {
    SampleRun run =
        SampleRun.of(
            NoDataProviderSample.class,
            new ConfigurableParameterResolver(
                p -> {
                  throw new IllegalStateException("deciding blew up");
                },
                p -> new CustomObject("never")));

    assertThat(run.failureMessages()).hasSize(1);
    assertThat(run.failureMessages().get(0))
        .contains(ConfigurableParameterResolver.class.getName() + ".supportsParameter() failed")
        .contains("parameter 0")
        .contains(NoDataProviderSample.class.getName() + ".test");
    assertThat(causeOfOnlyFailure(run)).hasMessage("deciding blew up");
  }

  @Test(description = "GITHUB-1164: a resolver throwing from resolveParameter keeps its cause")
  public void resolveParameterFailurePropagates() {
    SampleRun run =
        SampleRun.of(
            NoDataProviderSample.class,
            ConfigurableParameterResolver.answering(
                p -> {
                  throw new IllegalStateException("resolving blew up");
                }));

    assertThat(run.failureMessages()).hasSize(1);
    assertThat(run.failureMessages().get(0))
        .contains(ConfigurableParameterResolver.class.getName() + ".resolveParameter() failed")
        .contains("parameter 0")
        .contains(NoDataProviderSample.class.getName() + ".test");
    assertThat(causeOfOnlyFailure(run)).hasMessage("resolving blew up");
  }

  @Test(
      description =
          "GITHUB-1164: a parameter no resolver claims keeps the existing mismatch diagnostic")
  public void unsupportedParameterKeepsExistingBehaviour() {
    SampleRun run = SampleRun.of(UnsupportedParameterSample.class, new SampleParameterResolver());

    assertThat(run.failureMessages()).hasSize(1);
    assertThat(run.failureMessages().get(0))
        .contains(MethodMatcherException.class.getName())
        // The count is the method's own: the CustomObject nobody claims is still the provider's.
        .contains("Data provider mismatch: expected 2 arguments, got 1");
    assertThat(ParameterRecorder.invocationsOf("test")).isEmpty();
  }

  @Test(description = "GITHUB-1164: @NoInjection still hands the parameter to the data provider")
  public void noInjectionIsUnchanged() {
    SampleRun run = SampleRun.of(NoInjectionSample.class, new SampleParameterResolver());
    assertThat(run.failureMessages()).isEmpty();

    Object[] parameters = ParameterRecorder.onlyInvocationOf("test");
    assertThat(parameters).hasSize(1);
    assertThat(((Method) parameters[0]).getName()).isEqualTo("aMethodFromTheDataProvider");
  }

  @Test(description = "GITHUB-1164: a resolver can be registered with @Listeners")
  public void resolverRegisteredWithListenersAnnotation() {
    SampleRun run = SampleRun.of(ListenersAnnotationSample.class);
    assertThat(run.failureMessages()).isEmpty();

    Object[] parameters = ParameterRecorder.onlyInvocationOf("test");
    assertThat(parameters).hasSize(1);
    assertThat(parameters[0]).isInstanceOf(CustomObject.class);
  }

  @Test(
      description =
          "GITHUB-1164: a resolver failure on a data driven method fails that method, not the run")
  public void resolverFailureOnDataDrivenMethodFailsTheMethod() {
    SampleRun run =
        SampleRun.of(
            ResolvedBeforeDataProviderSample.class,
            ConfigurableParameterResolver.answering(
                p -> {
                  throw new IllegalStateException("resolving blew up");
                }));

    assertThat(run.failureMessages()).hasSize(1);
    assertThat(run.failureMessages().get(0))
        .contains(ConfigurableParameterResolver.class.getName() + ".resolveParameter() failed");
    assertThat(ParameterRecorder.invocationsOf("test")).isEmpty();
  }

  @Test(
      description =
          "GITHUB-1164: competing resolvers on a data driven method fail that method, not the run")
  public void competingResolversOnDataDrivenMethodFailTheMethod() {
    SampleRun run =
        SampleRun.of(
            ResolvedBeforeDataProviderSample.class,
            new SampleParameterResolver(),
            new CompetingParameterResolver());

    assertThat(run.failureMessages()).hasSize(1);
    assertThat(run.failureMessages().get(0)).contains("More than one IParameterResolver claims");
    assertThat(ParameterRecorder.invocationsOf("test")).isEmpty();
  }

  @Test(description = "GITHUB-1164: the varargs matcher works off the filtered parameter set")
  public void resolvedParameterBeforeVarargs() {
    SampleRun run = SampleRun.of(VarargsSample.class, new SampleParameterResolver());
    assertThat(run.failureMessages()).isEmpty();

    Object[] parameters = ParameterRecorder.onlyInvocationOf("test");
    assertThat(parameters).hasSize(2);
    assertThat(parameters[0]).isInstanceOf(CustomObject.class);
    assertThat((String[]) parameters[1]).containsExactly("one", "two", "three");
  }

  @Test(
      description =
          "GITHUB-1164: a retry that re-reads its row keeps the resolved value, and the natively"
              + " injected one with it")
  public void retryRereadingItsRowKeepsInjectedValues() {
    SampleRun run = SampleRun.of(RetryRereadingItsRowSample.class, new SampleParameterResolver());

    // Both methods fail on purpose, so both are retried once. What matters is that the second
    // attempt reached the body at all: it only can if the re-read row went back through the
    // matcher. The control method uses native injection alone, which is why this is not a
    // resolver-only fix.
    assertThat(ParameterRecorder.invocationsOf("nativeControl")).hasSize(2);
    assertThat(ParameterRecorder.invocationsOf("withResolver")).hasSize(2);
    assertThat(run.failureMessages())
        .noneSatisfy(message -> assertThat(message).contains("wrong number of arguments"));

    for (Object[] parameters : ParameterRecorder.invocationsOf("nativeControl")) {
      assertThat(parameters[0]).isEqualTo("value");
      assertThat(parameters[1]).isInstanceOf(ITestContext.class);
    }
    for (Object[] parameters : ParameterRecorder.invocationsOf("withResolver")) {
      assertThat(parameters[0]).isInstanceOf(CustomObject.class);
      assertThat(parameters[1]).isEqualTo("value");
    }
  }

  @Test(description = "GITHUB-1164: the diagnostic survives a value whose toString() throws")
  public void incompatibleValueThatCannotRenderItself() {
    SampleRun run =
        SampleRun.of(
            NoDataProviderSample.class,
            ConfigurableParameterResolver.answering(p -> new UnrenderableValue()));

    assertThat(run.failureMessages()).hasSize(1);
    assertThat(run.failureMessages().get(0))
        .contains(UnrenderableValue.class.getName())
        .contains("not assignable to")
        .contains(CustomObject.class.getName())
        .doesNotContain("toString() blew up");
  }

  @Test(
      description =
          "GITHUB-1164: an @Optional on a resolved parameter does not excuse the ones nobody owns")
  public void optionalOnResolvedParameterStillChecksTheOthers() {
    SampleRun run =
        SampleRun.of(OptionalOnResolvedParameterSample.class, new SampleParameterResolver());

    // The int is nobody's to supply, so the native injection check must still reject it, and name
    // it. Reading the unfiltered optional values would skip that check and leave the method
    // failing later with a data provider mismatch it never had a data provider for.
    assertThat(run.failureMessages()).hasSize(1);
    assertThat(run.failureMessages().get(0))
        .contains("Cannot inject @Test annotated Method [test]")
        .contains("int");
    assertThat(ParameterRecorder.invocationsOf("test")).isEmpty();
  }

  @Test(
      description =
          "GITHUB-1164: a resolved parameter sits beside one named by @Parameters, in either order")
  public void resolvedParameterBesideAnXmlParameter() {
    // @Parameters names only what testng.xml supplies, so its length is already the reduced count
    // -- one name for two declared parameters. Filtering the resolver out of the types must keep
    // that pairing, which is what indexes the value onto the right parameter.
    XmlSuite suite = createXmlSuite("suite");
    XmlTest xmlTest =
        createXmlTest(suite, "test", java.util.Collections.singletonMap("greeting", "bonjour"));
    createXmlClass(xmlTest, XmlParametersSample.class);

    ParameterRecorder.clear();
    TestNG testng = create(suite);
    TestListenerAdapter adapter = new TestListenerAdapter();
    testng.addListener(adapter);
    testng.addListener(new SampleParameterResolver());
    testng.run();

    assertThat(adapter.getFailedTests()).isEmpty();

    Object[] forward = ParameterRecorder.onlyInvocationOf("test");
    assertThat(forward[0]).isInstanceOf(CustomObject.class);
    assertThat(forward[1]).isEqualTo("bonjour");

    Object[] reversed = ParameterRecorder.onlyInvocationOf("reversed");
    assertThat(reversed[0]).isEqualTo("bonjour");
    assertThat(reversed[1]).isInstanceOf(CustomObject.class);
  }

  @Test(
      description =
          "GITHUB-1164: a mismatch diagnostic counts only what the data provider has to supply")
  public void mismatchDiagnosticLeavesTheResolvedParameterOut() {
    // ResolvedBeforeDataProviderSample declares (CustomObject, String) and its provider supplies
    // one value; a resolver that refuses the CustomObject makes that row one short of two.
    // Register one that owns it and hand the provider's row the wrong number: the message must
    // name one expected argument, not two.
    SampleRun run =
        SampleRun.of(TooManyDataProviderValuesSample.class, new SampleParameterResolver());

    assertThat(run.failureMessages()).hasSize(1);
    assertThat(run.failureMessages().get(0))
        .contains("Data provider mismatch: expected 1 argument, got 2");
    assertThat(ParameterRecorder.invocationsOf("test")).isEmpty();
  }

  @Test(
      description =
          "GITHUB-1164: a resolver that breaks on a retry fails that retry, and nothing else")
  public void resolverFailingOnRetryFailsTheRetry() {
    SampleRun run =
        SampleRun.of(RetryWithFailingResolverSample.class, new FailsOnSecondResolutionResolver());

    // The retry re-reads its row and re-resolves the parameter, which is where this resolver
    // throws. That must surface as the method's failure, with the resolver named, and must not
    // take the run down: the sibling method still executes.
    assertThat(run.failureMessages()).hasSize(1);
    assertThat(run.failureMessages().get(0))
        .contains(FailsOnSecondResolutionResolver.class.getName() + ".resolveParameter() failed")
        .contains(RetryWithFailingResolverSample.class.getName() + ".test");
    assertThat(ParameterRecorder.invocationsOf("test")).hasSize(1);
    assertThat(ParameterRecorder.invocationsOf("sibling")).hasSize(1);
  }

  @Test(
      description =
          "A retry whose data provider cannot rebuild the row reports that, instead of vanishing")
  public void dataProviderFailingOnRetryIsReported() {
    ParameterRecorder.clear();
    TestNG testng = create(RetryWithFailingDataProviderSample.class);
    TestListenerAdapter adapter = new TestListenerAdapter();
    testng.addListener(adapter);
    testng.run();

    // No resolver here. Before, the retry left the loop with nothing recorded, so the method --
    // which had failed -- ended up reported as one skip and no failure. The provider's exception
    // is now the result of the retry itself, with the status a first attempt would have been given.
    assertThat(adapter.getFailedTests()).isEmpty();
    assertThat(adapter.getSkippedTests()).hasSize(2);
    assertThat(adapter.getSkippedTests())
        .anySatisfy(
            result ->
                assertThat(result.getThrowable())
                    .hasMessageContaining("provider broke on the retry"));
    assertThat(ParameterRecorder.invocationsOf("test")).hasSize(1);
  }

  @Test(
      description =
          "GITHUB-1164: every retry is an invocation of its own, so it is resolved afresh -- with"
              + " the row cached, and with no data provider at all")
  public void retryResolvesAfresh() {
    CountingParameterResolver resolver = new CountingParameterResolver();
    SampleRun.of(RetriedWithCachedRowSample.class, resolver);

    for (String method : new String[] {"withDataProvider", "withoutDataProvider"}) {
      List<Object[]> attempts = ParameterRecorder.invocationsOf(method);
      assertThat(attempts).as(method).hasSize(2);
      assertThat(attempts.get(0)[0])
          .as(method + " retry gets its own value")
          .isNotSameAs(attempts.get(1)[0]);
    }
    assertThat(resolver.answers()).as("one resolution per attempt").hasSize(4);
  }

  @Test(
      description =
          "GITHUB-1164: TestNG injects only the first Method parameter, so a resolver may own the"
              + " second")
  public void secondMethodParameterIsResolvable() {
    SampleRun run = SampleRun.of(SecondMethodParameterSample.class, new MethodAnsweringResolver());
    assertThat(run.failureMessages()).isEmpty();

    Object[] parameters = ParameterRecorder.onlyInvocationOf("test");
    assertThat(((Method) parameters[0]).getName()).isEqualTo("test");
    assertThat(parameters[1]).isSameAs(MethodAnsweringResolver.ANSWER);
  }

  @Test(
      description =
          "GITHUB-1164: a resolver registered by @Listeners in one <test> serves every <test> of"
              + " the suite, including one listed before it")
  public void listenersResolverIsSuiteWide() {
    XmlSuite suite = createXmlSuite("suite");
    // The class with no @Listeners comes first: it can only be served by the other <test>'s.
    createXmlClass(createXmlTest(suite, "without"), NoDataProviderSample.class);
    createXmlClass(createXmlTest(suite, "with"), ListenersAnnotationSample.class);

    ParameterRecorder.clear();
    TestNG testng = create(suite);
    TestListenerAdapter adapter = new TestListenerAdapter();
    testng.addListener(adapter);
    testng.run();

    assertThat(adapter.getFailedTests()).isEmpty();
    List<Object[]> both = ParameterRecorder.invocationsOf("test");
    assertThat(both).hasSize(2);
    assertThat(both).allSatisfy(p -> assertThat(p[0]).isInstanceOf(CustomObject.class));
  }

  // ---- review round 3 ----

  @Test(description = "A retry that cannot rebuild its row still honors a recorded config failure")
  public void retryThatCannotRebuildItsRowKeepsHonoringConfigFailures() {
    ParameterRecorder.clear();
    TestNG testng = create(RetryThenConfigFailureSample.class);
    TestListenerAdapter adapter = new TestListenerAdapter();
    testng.addListener(adapter);
    testng.run();

    // The @AfterMethod failed after the first row's first attempt. Once that is on record, the
    // second row must be skipped, as it is when no retry ran out of rows to read.
    assertThat(adapter.getPassedTests()).isEmpty();
    assertThat(ParameterRecorder.invocationsOf("test"))
        .noneSatisfy(p -> assertThat(p[0]).isEqualTo("second"));
  }

  @Test(description = "A retry whose re-read row no longer fits fails that retry, not the method")
  public void retryWithARowThatNoLongerFitsKeepsTheRemainingRows() {
    ParameterRecorder.clear();
    TestNG testng = create(RetryRowShrinksSample.class);
    TestListenerAdapter adapter = new TestListenerAdapter();
    testng.addListener(adapter);
    testng.run();

    List<Object[]> rows = ParameterRecorder.invocationsOf("test");
    assertThat(rows).anySatisfy(p -> assertThat(p[0]).isEqualTo("c"));
    assertThat(adapter.getFailedTests())
        .anySatisfy(
            r -> {
              assertThat(r.getThrowable()).isInstanceOf(MethodMatcherException.class);
              assertThat(r.getParameters()).containsExactly("b");
            });
  }

  @Test(description = "GITHUB-1164: an array that is not the last declared parameter is no tail")
  public void arrayBeforeAResolvedParameterIsNotVarargs() {
    SampleRun run = SampleRun.of(ArrayBeforeResolvedSample.class, new SampleParameterResolver());

    assertThat(ParameterRecorder.invocationsOf("test")).isEmpty();
    assertThat(run.failureMessages()).hasSize(1);
    assertThat(run.failureMessages().get(0)).contains("Data provider mismatch");
  }

  @Test(description = "GITHUB-1164: an Object[] slot TestNG fills lands in its own position")
  public void objectArrayAfterAResolvedParameter() {
    SampleRun run =
        SampleRun.of(ObjectArrayAfterResolvedSample.class, new SampleParameterResolver());
    assertThat(run.failureMessages()).isEmpty();

    Object[] parameters = ParameterRecorder.onlyInvocationOf("test");
    assertThat(parameters[0]).isInstanceOf(CustomObject.class);
    assertThat(parameters[1]).isEqualTo("x");
    assertThat(parameters[2]).isNull();
  }

  @Test(description = "GITHUB-1164: an Object[] parameter is TestNG's, whatever a resolver says")
  public void objectArrayIsNeverOfferedToAResolver() {
    CountingParameterResolver resolver = new CountingParameterResolver();
    SampleRun claimed = SampleRun.of(ObjectArrayClaimedSample.class, resolver);
    SampleRun control = SampleRun.of(ObjectArrayControlSample.class);

    assertThat(resolver.answers()).as("never resolved").isEmpty();
    assertThat(claimed.failureMessages()).hasSameSizeAs(control.failureMessages());
    for (int i = 0; i < control.failureMessages().size(); i++) {
      assertThat(claimed.failureMessages().get(i))
          .isEqualTo(
              control
                  .failureMessages()
                  .get(i)
                  .replace(
                      ObjectArrayControlSample.class.getName(),
                      ObjectArrayClaimedSample.class.getName()));
    }
  }

  @Test(description = "GITHUB-1164: a parallel data provider resolves each row on the row's thread")
  public void parallelRowsResolveOnTheirOwnThread() {
    ThreadRecordingResolver resolver = new ThreadRecordingResolver();
    ParallelDataProviderSample.INVOKED_ON.clear();
    SampleRun run = SampleRun.of(ParallelDataProviderSample.class, resolver);
    assertThat(run.failureMessages()).isEmpty();

    assertThat(ParallelDataProviderSample.INVOKED_ON).hasSize(3);
    ParallelDataProviderSample.INVOKED_ON.forEach(
        (value, invokedOn) ->
            assertThat(resolver.resolvedOn().get(value))
                .as(value + " resolved on the thread that invoked it")
                .isSameAs(invokedOn));
  }

  @Test(description = "GITHUB-1164: a method reported as skipped per row resolves nothing")
  public void skippedRowsAreNotResolved() {
    CountingParameterResolver resolver = new CountingParameterResolver();
    ParameterRecorder.clear();
    TestNG testng = create(SkippedDataDrivenSample.class);
    testng.setReportAllDataDrivenTestsAsSkipped(true);
    TestListenerAdapter adapter = new TestListenerAdapter();
    testng.addListener(adapter);
    testng.addListener(resolver);
    testng.run();

    assertThat(adapter.getSkippedTests()).hasSize(2);
    assertThat(ParameterRecorder.invocationsOf("test")).isEmpty();
    assertThat(resolver.answers()).as("nothing to resolve for").isEmpty();
  }

  @Test(description = "GITHUB-1164: a retry whose re-read row was blanked is still resolved afresh")
  public void retryWithABlankedRowResolvesAfresh() {
    CountingParameterResolver resolver = new CountingParameterResolver();
    SampleRun.of(RetryWithBlankedRowSample.class, resolver, new RowDroppingInterceptor());

    List<Object[]> attempts = ParameterRecorder.invocationsOf("test");
    assertThat(attempts).hasSize(2);
    assertThat(attempts.get(0)[0]).isNotSameAs(attempts.get(1)[0]);
    assertThat(resolver.answers()).hasSize(2);
  }

  @Test(description = "GITHUB-1164: the exclusivity diagnostic names the resolvers in one order")
  public void competingResolversAreNamedInAStableOrder() {
    SampleRun run =
        SampleRun.of(
            NoDataProviderSample.class,
            new SampleParameterResolver(),
            new CompetingParameterResolver());

    assertThat(run.failureMessages().get(0))
        .contains(
            CompetingParameterResolver.class.getName()
                + ", "
                + SampleParameterResolver.class.getName());
  }

  @Test(description = "GITHUB-1164: a @NoInjection Method is offered to, and taken by, a resolver")
  public void noInjectionMethodCanBeClaimed() {
    SampleRun run = SampleRun.of(NoInjectionClaimedSample.class, new MethodAnsweringResolver());
    assertThat(run.failureMessages()).isEmpty();
    assertThat(ParameterRecorder.onlyInvocationOf("test")[0])
        .isSameAs(MethodAnsweringResolver.ANSWER);
  }

  @Test(description = "GITHUB-1164: a Guice-backed resolver, keyed by binding and by @Named")
  public void guiceBackedResolver() {
    XmlSuite suite = createXmlSuite("suite");
    suite.setParentModule(GuiceResolverModule.class.getName());
    createXmlClass(createXmlTest(suite, "test"), GuiceSample.class);

    ParameterRecorder.clear();
    TestNG testng = create(suite);
    TestListenerAdapter adapter = new TestListenerAdapter();
    testng.addListener(adapter);
    testng.addListener(new GuiceParameterResolver());
    testng.run();

    assertThat(adapter.getFailedTests())
        .as(
            adapter.getFailedTests().isEmpty()
                ? ""
                : String.valueOf(adapter.getFailedTests().get(0).getThrowable()))
        .isEmpty();
    Object[] p = ParameterRecorder.onlyInvocationOf("test");
    assertThat(((Method) p[0]).getName()).isEqualTo("test");
    assertThat(((GreetingService) p[1]).greet("Linus")).isEqualTo("hello Linus");
    assertThat(p[2]).isEqualTo("Linus");
    assertThat(p[3]).isEqualTo(List.of("Ada", "Grace"));
  }

  @Test(
      description =
          "GITHUB-1164: a resolver that throws on a cached-row retry fails that retry and nothing"
              + " else")
  public void resolverFailingOnCachedRowRetryKeepsTheRemainingRows() {
    ParameterRecorder.clear();
    TestNG testng = create(RetryWithCachedRowAndFailingResolverSample.class);
    TestListenerAdapter adapter = new TestListenerAdapter();
    testng.addListener(adapter);
    testng.addListener(new FailsOnSecondResolutionResolver());
    testng.run();

    List<Object[]> rows = ParameterRecorder.invocationsOf("test");
    assertThat(rows).extracting(r -> r[1]).contains("b", "c");
    assertThat(adapter.getFailedTests()).hasSize(1);
    ITestResult failed = adapter.getFailedTests().get(0);
    assertThat(failed.getThrowable())
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining(FailsOnSecondResolutionResolver.class.getName());
    assertThat(failed.getParameters()).hasSize(2).contains("a");
  }

  @Test(
      description =
          "GITHUB-3528: a resolver that throws on one sequential row fails that row and runs the"
              + " others")
  public void resolverFailingOnOneSequentialRowKeepsTheOthers() {
    AtomicInteger calls = new AtomicInteger();
    SampleRun run =
        SampleRun.of(
            SequentialResolverFailureSample.class,
            ConfigurableParameterResolver.answering(
                parameter -> {
                  if (calls.incrementAndGet() == 2) {
                    throw new IllegalStateException("resolving blew up");
                  }
                  return new CustomObject("ok");
                }));

    assertThat(ParameterRecorder.invocationsOf("test"))
        .extracting(row -> row[1])
        .containsExactly("a", "c");
    assertThat(run.failed()).hasSize(1);
    ITestResult failed = run.failed().get(0);
    assertThat(failed.getThrowable())
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining(ConfigurableParameterResolver.class.getName())
        .hasMessageContaining("resolveParameter() failed");
    assertThat(failed.getParameters()).contains("b");
  }

  @Test(description = "A sequential data provider still stops at the first row that does not fit")
  public void sequentialBadRowStopsTheMethod() {
    ParameterRecorder.clear();
    TestNG testng = create(SequentialBadRowSample.class);
    TestListenerAdapter adapter = new TestListenerAdapter();
    testng.addListener(adapter);
    testng.run();

    assertThat(ParameterRecorder.invocationsOf("test"))
        .extracting(row -> row[0])
        .containsExactly("a");
    assertThat(adapter.getFailedTests()).hasSize(1);
    assertThat(adapter.getFailedTests().get(0).getThrowable())
        .isInstanceOf(MethodMatcherException.class);
  }

  @Test(description = "A parallel data provider row that does not fit fails as itself, unwrapped")
  public void parallelBadRowFailsAsItself() {
    ParameterRecorder.clear();
    TestNG testng = create(ParallelBadRowSample.class);
    TestListenerAdapter adapter = new TestListenerAdapter();
    testng.addListener(adapter);
    testng.run();

    assertThat(ParameterRecorder.invocationsOf("test"))
        .extracting(r -> r[0])
        .containsExactlyInAnyOrder("a", "c");
    assertThat(adapter.getFailedTests()).hasSize(1);
    ITestResult failed = adapter.getFailedTests().get(0);
    // The exception a listener reads is the matcher's own, not a CompletionException around it,
    // and it carries the row that did not fit.
    assertThat(failed.getThrowable()).isInstanceOf(MethodMatcherException.class);
    assertThat(failed.getParameters()).containsExactly("b");
  }

  private static Throwable causeOfOnlyFailure(SampleRun run) {
    assertThat(run.failed()).hasSize(1);
    Throwable thrown = run.failed().get(0).getThrowable();
    assertThat(thrown).isNotNull();
    Throwable cause = thrown.getCause();
    assertThat(cause).as("the resolver failure keeps the original as its cause").isNotNull();
    return cause;
  }
}
