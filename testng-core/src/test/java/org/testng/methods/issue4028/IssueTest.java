package org.testng.methods.issue4028;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import org.testng.IConstructorOrMethod;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.internal.ConstructorOrMethod;
import org.testng.methods.samples.issue4028.MembersSample;
import org.testng.methods.samples.issue4028.MembersSample.Recorder;
import test.SimpleBaseTest;

public class IssueTest extends SimpleBaseTest {

  @Test(description = "GITHUB-4028")
  public void aListenerGetsTheMembersInThePublicType() throws Exception {
    Recorder.MEMBERS.clear();
    TestNG testng = create(MembersSample.class);
    testng.addListener(new Recorder());

    testng.run();

    assertThat(testng.getStatus()).isZero();
    assertThat(Recorder.MEMBERS)
        .extracting(IConstructorOrMethod::getExecutable)
        .containsExactly(
            MembersSample.class.getConstructor(String.class),
            MembersSample.class.getMethod("configuration"),
            MembersSample.class.getMethod("test"));
  }

  @Test(description = "GITHUB-4028")
  public void thePublicTypeDescribesAMethod() throws Exception {
    Method method = String.class.getMethod("charAt", int.class);
    IConstructorOrMethod member = new ConstructorOrMethod(method);

    assertThat(member.getExecutable()).isEqualTo(method);
    assertThat(member.getMethod()).isEqualTo(method);
    assertThat(member.getConstructor()).isNull();
    assertThat(member.getDeclaringClass()).isEqualTo(String.class);
    assertThat(member.getName()).isEqualTo("charAt");
    assertThat(member.getParameterTypes()).containsExactly(int.class);
  }

  @Test(description = "GITHUB-4028")
  public void thePublicTypeDescribesAConstructor() throws Exception {
    Constructor<?> constructor = String.class.getConstructor(char[].class);
    IConstructorOrMethod member = new ConstructorOrMethod(constructor);

    assertThat(member.getExecutable()).isEqualTo(constructor);
    assertThat(member.getMethod()).isNull();
    assertThat(member.getConstructor()).isEqualTo(constructor);
    assertThat(member.getName()).isEqualTo("java.lang.String");
  }
}
