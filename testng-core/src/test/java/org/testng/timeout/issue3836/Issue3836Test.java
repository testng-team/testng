package org.testng.timeout.issue3836;

import static org.assertj.core.api.Assertions.assertThat;

import org.testng.ITestNGListener;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.timeout.samples.issue3836.SleepySample;
import org.testng.xml.XmlSuite;
import test.SimpleBaseTest;

public class Issue3836Test extends SimpleBaseTest {

  @Test(description = "GITHUB-3836")
  public void zeroTimeOutMeansNoTimeOutUnderParallelMethods() {
    XmlSuite suite = createXmlSuite("issue3836");
    suite.setParallel(XmlSuite.ParallelMode.METHODS);
    suite.setThreadCount(1);
    suite.setTimeOut("0");
    createXmlTest(suite, "t", SleepySample.class);

    TestNG testng = create(suite);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener((ITestNGListener) listener);
    testng.run();

    assertThat(testng.getStatus()).isZero();
    assertThat(listener.getPassedTests()).hasSize(3);
    assertThat(listener.getFailedTests()).isEmpty();
  }
}
