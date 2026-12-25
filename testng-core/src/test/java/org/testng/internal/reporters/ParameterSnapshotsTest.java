package org.testng.internal.reporters;

import static java.util.Objects.requireNonNull;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.testng.ITestClass;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.annotations.Test;
import org.testng.internal.TestResult;

/**
 * The store and what it holds, on their own, with results built by hand: no TestNG run, so nothing
 * but this test ever touches the values it counts renderings of.
 */
public class ParameterSnapshotsTest {

  @Test(description = "Nothing is rendered until a reporter says it will read the snapshots")
  public void nothingIsCapturedUntilItIsRequested() {
    CountingParameter parameter = new CountingParameter("value");
    ParameterSnapshots snapshots = new ParameterSnapshots();

    ITestResult result = resultOf(parameter);
    snapshots.captureIfAbsent(result);

    assertThat(parameter.renderings()).isZero();
    assertThat(snapshots.find(result)).isNull();
  }

  @Test(description = "The reporting representation of an invocation is rendered at most once")
  public void repeatedCapturesRenderTheValueOnce() {
    CountingParameter parameter = new CountingParameter("value");
    ITestResult result = resultOf(parameter);
    ParameterSnapshots snapshots = requestedSnapshots();

    snapshots.captureIfAbsent(result);
    snapshots.captureIfAbsent(result);
    snapshots.captureIfAbsent(result);

    assertThat(parameter.renderings()).isEqualTo(1);
    assertThat(requireNonNull(snapshots.find(result)).renderedValues()).containsExactly("value");
  }

  @Test(
      description = "Two results that compare equal keep the values their own invocation ran with")
  public void snapshotsAreKeyedByResultIdentity() {
    ITestResult first = indistinguishable(resultOf(new CountingParameter("first")));
    ITestResult second = indistinguishable(resultOf(new CountingParameter("second")));
    // The premise: ITestResult is a public interface, and an implementation is free to do this.
    assertThat(first).isEqualTo(second);
    ParameterSnapshots snapshots = requestedSnapshots();

    snapshots.captureIfAbsent(first);
    snapshots.captureIfAbsent(second);

    assertThat(requireNonNull(snapshots.find(first)).renderedValues()).containsExactly("first");
    assertThat(requireNonNull(snapshots.find(second)).renderedValues()).containsExactly("second");
  }

  @Test(
      description =
          "A toString that throws is described rather than blowing up, and the capture and the"
              + " fallback describe it the same way")
  public void aRenderingThatThrowsIsNotAnError() {
    ITestResult result = resultOf(new ThrowingParameter());
    ParameterSnapshots snapshots = requestedSnapshots();

    snapshots.captureIfAbsent(result);

    // The exact spelling of that identity is ParameterValueTest's to pin; what this one is about is
    // that there is one at all, and that both paths answer it.
    List<String> captured = requireNonNull(snapshots.find(result)).renderedValues();
    assertThat(captured)
        .singleElement()
        .asString()
        .startsWith(ThrowingParameter.class.getName() + "@");
    // The other half: a run nothing was captured for renders the same value from the fallback, at
    // report time rather than at invocation time. Both paths run the same guard, which is the
    // point -- one of them used to be the reporter's last one.
    assertThat(
            requireNonNull(ParameterSnapshots.reportedParametersOf(null, result)).renderedValues())
        .isEqualTo(captured);
  }

  @Test(description = "A result a reporter will never print can be dropped before the run ends")
  public void discardedResultsAreForgotten() {
    ITestResult result = resultOf(new CountingParameter("value"));
    ParameterSnapshots snapshots = requestedSnapshots();
    snapshots.captureIfAbsent(result);

    snapshots.discard(result);

    assertThat(snapshots.find(result)).isNull();
  }

  @Test(
      description =
          "A store something reads once the invocations are over keeps what the live reporters are"
              + " done with")
  public void aStoreReadAfterTheInvocationsKeepsWhatIsOfferedBack() {
    ITestResult result = resultOf(new CountingParameter("value"));
    ParameterSnapshots snapshots = new ParameterSnapshots();
    snapshots.requestCaptureHeldUntilReporting();
    snapshots.captureIfAbsent(result);

    snapshots.discard(result);

    assertThat(requireNonNull(snapshots.find(result)).renderedValues()).containsExactly("value");
  }

  @Test(description = "A live reader arriving after a late one does not make the store drop again")
  public void aLiveRequestDoesNotCancelALateOne() {
    assertKeptAfterDiscard(
        snapshots -> {
          snapshots.requestCaptureHeldUntilReporting();
          snapshots.requestCapture();
        });
  }

  @Test(description = "A late reader arriving after a live one stops the store dropping")
  public void aLateRequestDoesNotCancelALiveOne() {
    assertKeptAfterDiscard(
        snapshots -> {
          snapshots.requestCapture();
          snapshots.requestCaptureHeldUntilReporting();
        });
  }

  /** Asks in the given order, then offers a captured result back and expects it kept. */
  private static void assertKeptAfterDiscard(Consumer<ParameterSnapshots> requests) {
    ITestResult result = resultOf(new CountingParameter("value"));
    ParameterSnapshots snapshots = new ParameterSnapshots();
    requests.accept(snapshots);
    snapshots.captureIfAbsent(result);

    snapshots.discard(result);

    assertThat(requireNonNull(snapshots.find(result)).renderedValues()).containsExactly("value");
  }

  @Test(
      description =
          "A data provider that supplied the wrong number of values leaves the counts to report"
              + " instead of the values")
  public void aCountMismatchIsReportedInsteadOfTheValues() {
    CountingParameter parameter = new CountingParameter("value");

    ParameterSnapshot snapshot =
        requireNonNull(
            ParameterSnapshot.of(
                new Object[] {parameter, parameter}, new Class<?>[] {Object.class}));

    assertThat(snapshot.hasCountMismatch()).isTrue();
    assertThat(snapshot.suppliedCount()).isEqualTo(2);
    assertThat(snapshot.expectedCount()).isEqualTo(1);
    assertThat(snapshot.renderedValues()).isEmpty();
    // There is no type to render a value against, so nothing was rendered.
    assertThat(parameter.renderings()).isZero();
  }

  @Test(description = "GITHUB-4044: a report shows the value that a listener put in the result")
  public void aReplacedValueIsReportedAndRenderedOnce() {
    CountingParameter secret = new CountingParameter("secret");
    CountingParameter mask = new CountingParameter("mask");
    ITestResult result = resultOf(secret);
    ParameterSnapshots snapshots = requestedSnapshots();
    snapshots.captureIfAbsent(result);

    result.setParameters(new Object[] {mask});

    assertThat(reportedBy(snapshots, result)).containsExactly("mask");
    assertThat(reportedBy(snapshots, result)).containsExactly("mask");
    assertThat(mask.renderings()).isEqualTo(1);
  }

  @Test(description = "Hiding one value does not lose the first state of the other ones")
  public void theOtherValuesKeepTheTextOfTheirInvocation() {
    StringBuilder changedByTheTest = new StringBuilder("before");
    ITestResult result = resultOf(changedByTheTest, "secret");
    ParameterSnapshots snapshots = requestedSnapshots();
    snapshots.captureIfAbsent(result);

    changedByTheTest.append(" and after");
    result.setParameters(new Object[] {changedByTheTest, "mask"});

    assertThat(reportedBy(snapshots, result)).containsExactly("before", "mask");
  }

  @Test(description = "Neither does it lose the first state of a value that TestNG clones")
  public void aClonedValueThatAListenerPassesOnKeepsItsText() {
    StringBuilder changedByTheTest = new StringBuilder("before");
    ITestResult result = resultOf(new ArrayList<>(List.of(changedByTheTest)), "secret");
    ParameterSnapshots snapshots = requestedSnapshots();
    snapshots.captureIfAbsent(result);

    result.setParameters(new Object[] {result.getParameters()[0], "mask"});
    changedByTheTest.append(" and after");

    assertThat(reportedBy(snapshots, result)).containsExactly("[before]", "mask");
  }

  @Test(description = "A listener can replace a value by null, and null by a value")
  public void nullIsAReplacementLikeAnother() {
    ITestResult result = resultOf("secret", "", "");
    result.setParameters(new Object[] {"secret", null, null});
    ParameterSnapshots snapshots = requestedSnapshots();
    snapshots.captureIfAbsent(result);

    result.setParameters(new Object[] {null, "value", null});

    assertThat(reportedBy(snapshots, result)).containsExactly("null", "value", "null");
  }

  @Test(description = "An object that a listener puts back counts as a new replacement")
  public void aValueThatComesBackIsReportedInItsStateAtThatTime() {
    StringBuilder first = new StringBuilder("before");
    ITestResult result = resultOf(first);
    ParameterSnapshots snapshots = requestedSnapshots();
    snapshots.captureIfAbsent(result);
    first.append(" and after");

    // No report reads the replacement, so the store still has the first text.
    result.setParameters(new Object[] {"mask"});
    result.setParameters(new Object[] {first});
    assertThat(reportedBy(snapshots, result)).containsExactly("before");

    result.setParameters(new Object[] {"mask"});
    assertThat(reportedBy(snapshots, result)).containsExactly("mask");
    result.setParameters(new Object[] {first});
    assertThat(reportedBy(snapshots, result)).containsExactly("before and after");
  }

  @Test(description = "A listener can also remove the values")
  public void removedValuesAreNotReported() {
    ITestResult result = resultOf("user", "secret");
    ParameterSnapshots snapshots = requestedSnapshots();
    snapshots.captureIfAbsent(result);

    result.setParameters(new Object[] {"user"});
    ParameterSnapshot tooFew =
        requireNonNull(ParameterSnapshots.reportedParametersOf(snapshots, result));
    assertThat(tooFew.hasCountMismatch()).isTrue();
    assertThat(tooFew.values()).isEmpty();

    result.setParameters(new Object[0]);
    assertThat(ParameterSnapshots.reportedParametersOf(snapshots, result)).isNull();
  }

  private static List<String> reportedBy(ParameterSnapshots snapshots, ITestResult result) {
    return requireNonNull(ParameterSnapshots.reportedParametersOf(snapshots, result)).plainValues();
  }

  private static ParameterSnapshots requestedSnapshots() {
    ParameterSnapshots snapshots = new ParameterSnapshots();
    snapshots.requestCapture();
    return snapshots;
  }

  /** A result carrying the given values, declared as plain objects so they render as themselves. */
  private static ITestResult resultOf(Object... parameters) {
    Class<?>[] parameterTypes = new Class<?>[parameters.length];
    Arrays.fill(parameterTypes, Object.class);
    ITestClass testClass = mock(ITestClass.class);
    when(testClass.getName()).thenReturn("testClass");
    ITestNGMethod method = mock(ITestNGMethod.class);
    when(method.getParameterTypes()).thenReturn(parameterTypes);
    when(method.getMethodName()).thenReturn("testMethod");
    when(method.getTestClass()).thenReturn(testClass);

    return TestResult.newTestResult(method, parameters, 0);
  }

  /** The same result, seen through an {@link ITestResult} that says it equals any other. */
  private static ITestResult indistinguishable(ITestResult delegate) {
    return (ITestResult)
        Proxy.newProxyInstance(
            ITestResult.class.getClassLoader(),
            new Class<?>[] {ITestResult.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "equals":
                  return args[0] instanceof ITestResult;
                case "hashCode":
                  return 0;
                default:
                  return method.invoke(delegate, args);
              }
            });
  }

  /** A value that counts how often it has been rendered, and that no clone() can copy. */
  private static final class CountingParameter {

    private final String value;
    private final AtomicInteger renderings = new AtomicInteger();

    CountingParameter(String value) {
      this.value = value;
    }

    int renderings() {
      return renderings.get();
    }

    @Override
    public String toString() {
      renderings.incrementAndGet();
      return value;
    }
  }

  private static final class ThrowingParameter {

    @Override
    public String toString() {
      throw new IllegalStateException("this parameter cannot be rendered");
    }
  }
}
