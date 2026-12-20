package org.testng.reporters;

import java.util.List;
import java.util.Properties;
import org.testng.ISuite;
import org.testng.internal.Utils;
import org.testng.internal.reporters.ReportPathResolver;
import org.testng.xml.XmlSuite;

/**
 * A reporter that writes the results of all suites to one XML file. {@link #fileName} gives the
 * name of the file. It writes the file to the output directory of its configuration. When that is
 * empty, it uses the output directory of the run. The file fragmentation level decides where each
 * suite goes. See {@link #writeSuite}.
 *
 * <p>With the default listeners on, TestNG adds this reporter. When the run asks for one result
 * file for each suite, TestNG adds {@link PerSuiteXMLReporter} instead.
 */
public class XMLReporter extends AbstractXmlReporter {

  @Override
  public void generateReport(
      List<XmlSuite> xmlSuites, List<ISuite> suites, String outputDirectory) {
    if (Utils.isStringEmpty(getConfig().getOutputDirectory())) {
      getConfig().setOutputDirectory(outputDirectory);
    }

    // Add up the counts of all suites.
    Count count = Count.Builder.builder().build();
    for (ISuite s : suites) {
      count.add(computeCountForSuite(s));
    }

    XMLStringBuffer rootBuffer = new XMLStringBuffer();
    Properties p = writeSummaryCount(count);
    rootBuffer.push(XMLReporterConfig.TAG_TESTNG_RESULTS, p);
    writeReporterOutput(rootBuffer);
    for (ISuite suite : suites) {
      writeSuite(rootBuffer, suite);
    }
    rootBuffer.pop();
    Utils.writeUtf8File(
        getConfig().getOutputDirectory(),
        ReportPathResolver.component(fileName()),
        rootBuffer,
        null /* no prefix */);
  }
}
