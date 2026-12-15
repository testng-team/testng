package org.testng.factory.issue3808;

import static org.assertj.core.api.Assertions.assertThat;

import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.factory.samples.issue3808.OuterFactorySample;
import test.SimpleBaseTest;

/** An inner test class gets an instance of its outer class when the outer class has a factory. */
public class IssueTest extends SimpleBaseTest {

  @DataProvider
  public static Object[][] lazy() {
    return new Object[][] {{false}, {true}};
  }

  @Test(description = "GITHUB-3808", dataProvider = "lazy")
  public void innerClassOfAFactoryClassRuns(boolean lazy) {
    OuterFactorySample.RUNS.clear();
    TestNG testng = create(OuterFactorySample.class, OuterFactorySample.Inner.class);
    testng.setLazyFactoryInstantiation(lazy);
    testng.run();

    assertThat(testng.getStatus()).isZero();
    assertThat(OuterFactorySample.RUNS)
        .hasSize(3)
        .contains("outer 1", "outer 2")
        .containsAnyOf("inner 1", "inner 2");
  }
}
