package org.testng.listeners;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.testng.IExecutionListener;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.internal.ExitCode;
import org.testng.listeners.samples.ExecutionListener1SampleTest;
import org.testng.listeners.samples.ExecutionListener2SampleTest;
import org.testng.listeners.samples.FailingExecutionListenerSampleTest;
import org.testng.xml.XmlSuite;
import test.SimpleBaseTest;

public class ExecutionListenerTest extends SimpleBaseTest {

  public static class ExecutionListener implements IExecutionListener {
    public static boolean m_start = false;
    public static boolean m_finish = false;

    @Override
    public void onExecutionStart() {
      m_start = true;
    }

    @Override
    public void onExecutionFinish() {
      m_finish = true;
    }
  }

  @Test
  public void executionListenerWithXml() {
    runTest(ExecutionListener1SampleTest.class, true /* add listener */, true /* should run */);
  }

  @Test
  public void executionListenerWithoutListener() {
    runTest(
        ExecutionListener1SampleTest.class,
        false /* don't add listener */,
        false /* should not run */);
  }

  @Test
  public void executionListenerAnnotation() {
    runTest(
        ExecutionListener2SampleTest.class, false /* don't add listener */, true /* should run */);
  }

  public static class RecordingExecutionListener implements IExecutionListener {
    static final List<String> CALLS = new ArrayList<>();

    @Override
    public void onExecutionStart() {
      CALLS.add("recording-start");
    }

    @Override
    public void onExecutionFinish() {
      CALLS.add("recording-finish");
    }
  }

  public static class FirstThrowingExecutionListener implements IExecutionListener {
    final IllegalStateException failure = new IllegalStateException("first fails");

    @Override
    public void onExecutionStart() {
      RecordingExecutionListener.CALLS.add("first-start");
    }

    @Override
    public void onExecutionFinish() {
      RecordingExecutionListener.CALLS.add("first-finish");
      throw failure;
    }
  }

  public static class SecondThrowingExecutionListener implements IExecutionListener {
    final IllegalStateException failure = new IllegalStateException("second fails");

    @Override
    public void onExecutionFinish() {
      RecordingExecutionListener.CALLS.add("second-finish");
      throw failure;
    }
  }

  public static class ThrowingStartExecutionListener implements IExecutionListener {
    final IllegalStateException failure = new IllegalStateException("start fails");

    @Override
    public void onExecutionStart() {
      RecordingExecutionListener.CALLS.add("throwing-start");
      throw failure;
    }
  }

  @Test
  public void aThrowingFinishListenerDoesNotStopTheOtherFinishListeners() {
    XmlSuite s = createXmlSuite("ExecutionListener");
    createXmlTest(s, "Test", ExecutionListener1SampleTest.class.getName());
    TestNG tng = create();
    tng.setXmlSuites(List.of(s));
    FirstThrowingExecutionListener first = new FirstThrowingExecutionListener();
    SecondThrowingExecutionListener second = new SecondThrowingExecutionListener();
    tng.addListener(new RecordingExecutionListener());
    tng.addListener(first);
    tng.addListener(second);
    RecordingExecutionListener.CALLS.clear();

    // Finish listeners run in reverse registration order, so the second thrower fails first.
    assertThatThrownBy(tng::run)
        .isSameAs(second.failure)
        .satisfies(e -> assertThat(e.getSuppressed()).containsExactly(first.failure));
    assertThat(RecordingExecutionListener.CALLS)
        .containsExactly(
            "recording-start", "first-start", "second-finish", "first-finish", "recording-finish");
    // The exit code listener still ran, so the status reflects the passing test.
    assertThat(tng.getStatus()).isZero();
  }

  @Test
  public void aThrowingStartListenerDoesNotStopTheOtherStartListeners() {
    XmlSuite s = createXmlSuite("ExecutionListener");
    createXmlTest(s, "Test", ExecutionListener1SampleTest.class.getName());
    TestNG tng = create();
    tng.setXmlSuites(List.of(s));
    ThrowingStartExecutionListener throwing = new ThrowingStartExecutionListener();
    tng.addListener(throwing);
    tng.addListener(new RecordingExecutionListener());
    RecordingExecutionListener.CALLS.clear();

    assertThatThrownBy(tng::run).isSameAs(throwing.failure);
    assertThat(RecordingExecutionListener.CALLS)
        .containsExactly("throwing-start", "recording-start");
  }

  @Test
  public void aFailingTestStillProducesANonzeroStatusWhenFinishListenersThrow() {
    XmlSuite s = createXmlSuite("ExecutionListener");
    createXmlTest(s, "Test", FailingExecutionListenerSampleTest.class.getName());
    TestNG tng = create();
    tng.setXmlSuites(List.of(s));
    FirstThrowingExecutionListener first = new FirstThrowingExecutionListener();
    tng.addListener(first);
    RecordingExecutionListener.CALLS.clear();

    assertThatThrownBy(tng::run).isSameAs(first.failure);
    assertThat(RecordingExecutionListener.CALLS).containsExactly("first-start", "first-finish");
    // The exit code listener still ran after the throwing finish listener, so the
    // status reflects the failing test rather than the listener failure.
    assertThat(tng.getStatus()).isEqualTo(ExitCode.FAILED);
  }

  private void runTest(Class<?> listenerClass, boolean addListener, boolean expected) {
    XmlSuite s = createXmlSuite("ExecutionListener");
    createXmlTest(s, "Test", listenerClass.getName());

    if (addListener) {
      s.addListener(ExecutionListener.class.getName());
    }
    TestNG tng = create();
    tng.setXmlSuites(List.of(s));
    ExecutionListener.m_start = false;
    ExecutionListener.m_finish = false;
    tng.run();

    assertThat(ExecutionListener.m_start).isEqualTo(expected);
    assertThat(ExecutionListener.m_finish).isEqualTo(expected);
  }
}
