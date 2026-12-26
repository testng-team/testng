package org.testng.reporters;

import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;
import org.testng.ISuite;
import org.testng.ISuiteResult;
import org.testng.ITestContext;
import org.testng.ITestResult;
import org.testng.Reporter;
import org.testng.internal.Utils;
import org.testng.internal.reporters.ReportPathResolver;
import org.testng.xml.XmlSuite;

/**
 * Writes an XML report for each suite. It writes the report to a directory for the suite, in the
 * output directory. {@link ReportPathResolver#directory} decides the name of that directory. Its
 * {@code <reporter-output>} element holds the {@link org.testng.Reporter} output of the passed and
 * failed tests and configuration methods of the suite, and of the tests that failed within the
 * success percentage.
 *
 * <p>At the file fragmentation level {@link XMLReporterConfig#FF_LEVEL_SUITE_RESULT}, the result of
 * each {@code <test>} goes into a file of its own, next to the report. The report then names that
 * file in a {@code url} attribute. See {@link XMLSuiteResultWriter}.
 */
public class PerSuiteXMLReporter extends AbstractXmlReporter {

  @Override
  public void generateReport(
      List<XmlSuite> xmlSuites, List<ISuite> suites, String outputDirectory) {
    if (Utils.isStringEmpty(getConfig().getOutputDirectory())) {
      getConfig().setOutputDirectory(outputDirectory);
    }

    for (ISuite s : suites) {
      Count count = computeCountForSuite(s);
      XMLStringBuffer rootBuffer = new XMLStringBuffer();
      Properties p = writeSummaryCount(count);
      rootBuffer.push(XMLReporterConfig.TAG_TESTNG_RESULTS, p);
      writeReporterOutput(rootBuffer, getOutput(s));
      writeSuite(rootBuffer, s, /* perSuite= */ true);
      rootBuffer.pop();
      String dir =
          ReportPathResolver.directory(getConfig().getOutputDirectory(), s.getName()).toString();
      Utils.writeUtf8File(
          dir, ReportPathResolver.component(fileName()), rootBuffer, null /* no prefix */);
    }
  }

  private List<String> getOutput(ISuite iSuite) {
    return iSuite.getResults().values().stream()
        .map(ISuiteResult::getTestContext)
        .flatMap(each -> results(each).stream())
        .flatMap(each -> Reporter.getOutput(each).stream())
        .collect(Collectors.toList());
  }

  private Set<ITestResult> results(ITestContext context) {
    Set<ITestResult> result = new HashSet<>(context.getPassedConfigurations().getAllResults());
    result.addAll(context.getFailedConfigurations().getAllResults());
    result.addAll(context.getPassedTests().getAllResults());
    result.addAll(context.getFailedTests().getAllResults());
    result.addAll(context.getFailedButWithinSuccessPercentageTests().getAllResults());
    return result;
  }
}
