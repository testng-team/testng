package org.testng.dependent;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.dependent.samples.GroupByInstancesSampleTest;
import org.testng.dependent.samples.GroupDependencySample;
import org.testng.dependent.samples.SharedPreparationSample;
import org.testng.xml.XmlSuite;
import test.SimpleBaseTest;

public class GroupByInstancesTest extends SimpleBaseTest {

  @Test
  public void dontGroupByInstances() {
    runTest(false);
  }

  @Test
  public void groupByInstances() {
    runTest(true);
  }

  @DataProvider
  public static Object[][] factoryModes() {
    return new Object[][] {{false}, {true}};
  }

  @Test(description = "GITHUB-1002", dataProvider = "factoryModes")
  public void eachInstanceRunsItsGroupDependenciesInOrder(boolean lazy) {
    TestNG testng = create(GroupDependencySample.class);
    testng.setGroupByInstances(true);
    testng.setLazyFactoryInstantiation(lazy);
    List<ITestResult> passed = runGroupDependencies(testng);
    assertThat(passed)
        .extracting(ITestResult::getName)
        .containsExactly("prepare", "execute", "finish", "prepare", "execute", "finish");
    Object first = passed.get(0).getInstance();
    Object second = passed.get(3).getInstance();
    assertThat(first).isNotSameAs(second);
    assertThat(passed)
        .extracting(ITestResult::getInstance)
        .containsExactly(first, first, first, second, second, second);
  }

  @Test(description = "GITHUB-1002")
  public void withoutGroupingEachGroupWaitsForAllInstances() {
    List<ITestResult> passed = runGroupDependencies(create(GroupDependencySample.class));
    assertThat(passed)
        .extracting(ITestResult::getName)
        .containsExactly("prepare", "prepare", "execute", "execute", "finish", "finish");
    for (int i = 0; i < passed.size(); i += 2) {
      assertThat(passed.subList(i, i + 2))
          .extracting(result -> ((GroupDependencySample) result.getInstance()).name)
          .containsExactlyInAnyOrder("a", "b");
    }
  }

  @Test(description = "GITHUB-1002")
  public void anInterceptorCanLeaveTheOnlyGroupMemberOnAnotherInstance() {
    TestNG testng = create(GroupDependencySample.class);
    testng.setGroupByInstances(true);
    testng.setParallel(XmlSuite.ParallelMode.INSTANCES);
    testng.setMethodInterceptor(
        (methods, context) ->
            methods.stream()
                .filter(
                    m -> {
                      String name = ((GroupDependencySample) m.getInstance()).name;
                      return m.getMethod().getMethodName().equals("prepare")
                          ? name.equals("a")
                          : name.equals("b");
                    })
                .collect(Collectors.toList()));
    List<ITestResult> passed = runGroupDependencies(testng);
    assertThat(passed)
        .extracting(
            result -> result.getName() + "#" + ((GroupDependencySample) result.getInstance()).name)
        .containsExactly("prepare#a", "execute#b", "finish#b");
    assertThat(passed.get(1).getMethod().upstreamDependencies())
        .containsExactly(passed.get(0).getMethod());
    assertThat(passed.get(2).getMethod().upstreamDependencies())
        .containsExactlyInAnyOrder(passed.get(0).getMethod(), passed.get(1).getMethod());
  }

  @Test(description = "GITHUB-1002")
  public void aFailedGroupMemberInAnotherClassStillSkipsBothInstances() {
    TestNG testng = create(SharedPreparationSample.class, GroupDependencySample.class);
    testng.setGroupByInstances(true);
    testng.setParallel(XmlSuite.ParallelMode.INSTANCES);
    TestListenerAdapter results = new TestListenerAdapter();
    testng.addListener(results);
    testng.run();
    assertThat(results.getPassedTests())
        .extracting(ITestResult::getName)
        .containsExactly("prepare", "prepare");
    assertThat(results.getFailedTests()).extracting(ITestResult::getName).containsExactly("shared");
    assertThat(results.getSkippedTests())
        .extracting(ITestResult::getName)
        .containsExactlyInAnyOrder("execute", "execute", "finish", "finish");
  }

  private static List<ITestResult> runGroupDependencies(TestNG testng) {
    TestListenerAdapter results = new TestListenerAdapter();
    testng.addListener(results);
    testng.run();
    assertThat(results.getFailedTests()).isEmpty();
    assertThat(results.getSkippedTests()).isEmpty();
    return results.getPassedTests();
  }

  private void runTest(boolean group) {
    TestNG tng = create(GroupByInstancesSampleTest.class);
    GroupByInstancesSampleTest.m_log = new ArrayList<>();
    tng.setGroupByInstances(group);
    tng.run();

    List<String> log = GroupByInstancesSampleTest.m_log;
    int i = 0;
    if (group) {
      assertThat(log.get(i++).startsWith("signIn")).isTrue();
      assertThat(log.get(i++).startsWith("signOut")).isTrue();
      assertThat(log.get(i++).startsWith("signIn")).isTrue();
      assertThat(log.get(i++).startsWith("signOut")).isTrue();
    } else {
      assertThat(log.get(i++).startsWith("signIn")).isTrue();
      assertThat(log.get(i++).startsWith("signIn")).isTrue();
      assertThat(log.get(i++).startsWith("signOut")).isTrue();
      assertThat(log.get(i++).startsWith("signOut")).isTrue();
    }
  }
}
