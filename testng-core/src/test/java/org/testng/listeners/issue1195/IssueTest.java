package org.testng.listeners.issue1195;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.xml.XmlPackage;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;
import test.SimpleBaseTest;

/**
 * GITHUB-1195. The {@code @Listeners} annotation of a class without a test method in the run adds
 * no listener.
 */
public class IssueTest extends SimpleBaseTest {

  private static final String SCANNED_PACKAGE = "org.testng.listeners.samples.issue1195";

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
