package org.testng.methods.issue4028;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Executable;
import org.testng.ITestNGMethod;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.internal.WrappedTestNGMethod;
import org.testng.methods.samples.issue4028.ExecutableSample;
import org.testng.methods.samples.issue4028.ExecutableSample.Recorder;
import test.SimpleBaseTest;

public class IssueTest extends SimpleBaseTest {

  @Test(description = "GITHUB-4028")
  public void theExecutableIsTheJavaMethodOrConstructor() throws Exception {
    Recorder.EXECUTABLES.clear();
    TestNG testng = create(ExecutableSample.class);
    testng.addListener(new Recorder());

    testng.run();

    assertThat(testng.getStatus()).isZero();
    assertThat(Recorder.EXECUTABLES)
        .containsExactly(
            ExecutableSample.class.getConstructor(String.class),
            ExecutableSample.class.getMethod("configuration"),
            ExecutableSample.class.getMethod("test"));
  }

  /** The wrapped object can implement only the new method. */
  @Test(description = "GITHUB-4028")
  public void aWrappedMethodAsksTheObjectThatItWraps() throws Exception {
    Executable executable = ExecutableSample.class.getMethod("test");
    ITestNGMethod wrapped = mock(ITestNGMethod.class);
    when(wrapped.getExecutable()).thenReturn(executable);

    assertThat(new WrappedTestNGMethod(wrapped).getExecutable()).isEqualTo(executable);
  }
}
