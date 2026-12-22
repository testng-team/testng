package org.testng.reporters;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;
import org.testng.IDataProviderMethod;
import org.testng.IResultMap;
import org.testng.ISuiteResult;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.Reporter;
import org.testng.annotations.CustomAttribute;
import org.testng.internal.Utils;
import org.testng.internal.reporters.ParameterSnapshot;
import org.testng.internal.reporters.ParameterSnapshots;
import org.testng.internal.reporters.ParameterValue;
import org.testng.internal.reporters.ReportPathResolver;
import org.testng.util.Strings;

/**
 * Writes the result of one {@code <test>} to an XML buffer, as a {@code <test>} element. At the
 * file fragmentation level {@link XMLReporterConfig#FF_LEVEL_SUITE_RESULT}, it writes the element
 * to a file of its own instead. Then the buffer gets only a {@code <test>} element whose {@code
 * url} attribute names that file.
 *
 * @author Cosmin Marginean, Mar 16, 2007
 */
public class XMLSuiteResultWriter {

  private final XMLReporterConfig config;
  private final ICustomizeXmlReport customizer;

  /**
   * Creates a writer.
   *
   * @param config the settings of the report.
   * @param customizer adds custom tags to each {@code <test-method>} element.
   */
  public XMLSuiteResultWriter(XMLReporterConfig config, ICustomizeXmlReport customizer) {
    this.config = config;
    this.customizer = customizer;
  }

  /**
   * Writes the result of one {@code <test>} to {@code xmlBuffer}. At the file fragmentation level
   * {@link XMLReporterConfig#FF_LEVEL_SUITE_RESULT}, it writes the result to a file named after the
   * test, in a directory named after the suite, in the output directory. Then {@code xmlBuffer}
   * gets only the name of that file, in a {@code url} attribute.
   *
   * @param xmlBuffer the buffer to write the result to, or the name of the file.
   * @param suiteResult the result to write.
   */
  public void writeSuiteResult(XMLStringBuffer xmlBuffer, ISuiteResult suiteResult) {
    if (XMLReporterConfig.FF_LEVEL_SUITE_RESULT != config.getFileFragmentationLevel()) {
      writeAllToBuffer(xmlBuffer, suiteResult);
    } else {
      String parentDir =
          ReportPathResolver.directory(
                  config.getOutputDirectory(), suiteResult.getTestContext().getSuite().getName())
              .toString();
      File file = referenceSuiteResult(xmlBuffer, parentDir, suiteResult);
      XMLStringBuffer suiteXmlBuffer = new XMLStringBuffer();
      writeAllToBuffer(suiteXmlBuffer, suiteResult);
      Utils.writeUtf8File(
          file.getAbsoluteFile().getParent(), file.getName(), suiteXmlBuffer.toXML());
    }
  }

  private void writeAllToBuffer(XMLStringBuffer xmlBuffer, ISuiteResult suiteResult) {
    xmlBuffer.push(XMLReporterConfig.TAG_TEST, getSuiteResultAttributes(suiteResult));
    Set<ITestResult> testResults = new LinkedHashSet<>();
    ITestContext testContext = suiteResult.getTestContext();
    addAllTestResults(testResults, testContext.getPassedTests());
    addAllTestResults(testResults, testContext.getFailedTests());
    addAllTestResults(testResults, testContext.getSkippedTests());
    addAllTestResults(testResults, testContext.getPassedConfigurations());
    addAllTestResults(testResults, testContext.getSkippedConfigurations());
    addAllTestResults(testResults, testContext.getFailedConfigurations());
    addAllTestResults(testResults, testContext.getFailedButWithinSuccessPercentageTests());
    addTestResults(xmlBuffer, testResults);
    xmlBuffer.pop();
  }

  private void addAllTestResults(Set<ITestResult> testResults, IResultMap resultMap) {
    if (resultMap != null) {
      // Add the results in the order that they started.
      testResults.addAll(
          resultMap.getAllResults().stream()
              .sorted((o1, o2) -> (int) (o1.getStartMillis() - o2.getStartMillis()))
              .collect(Collectors.toCollection(LinkedHashSet::new)));
    }
  }

  private File referenceSuiteResult(
      XMLStringBuffer xmlBuffer, String parentDir, ISuiteResult suiteResult) {
    Properties attrs = new Properties();
    String suiteResultName =
        ReportPathResolver.component(suiteResult.getTestContext().getName()) + ".xml";
    attrs.setProperty(XMLReporterConfig.ATTR_URL, suiteResultName);
    xmlBuffer.addEmptyElement(XMLReporterConfig.TAG_TEST, attrs);
    return new File(parentDir + File.separatorChar + suiteResultName);
  }

  private Properties getSuiteResultAttributes(ISuiteResult suiteResult) {
    Properties attributes = new Properties();
    ITestContext tc = suiteResult.getTestContext();
    String testName = tc.getName();
    if (testName != null) {
      // Properties rejects a null value. A test context that TestNG builds always has a name.
      // XmlTest gives a default name to a <test> that has none, also in a YAML suite.
      attributes.setProperty(XMLReporterConfig.ATTR_NAME, testName);
    }
    XMLReporter.setDurationAttributes(
        config, attributes, tc.getStartInstant(), Utils.requireEndInstantOf(tc));
    return attributes;
  }

  private void addTestResults(XMLStringBuffer xmlBuffer, Set<ITestResult> testResults) {
    Map<String, List<ITestResult>> testsGroupedByClass = buildTestClassGroups(testResults);
    for (Map.Entry<String, List<ITestResult>> result : testsGroupedByClass.entrySet()) {
      Properties attributes = buildProperties(result);

      xmlBuffer.push(XMLReporterConfig.TAG_CLASS, attributes);
      List<ITestResult> sortedResults = result.getValue();
      sortedResults.sort(Comparator.naturalOrder());
      for (ITestResult testResult : sortedResults) {
        addTestResult(xmlBuffer, testResult);
      }
      xmlBuffer.pop();
    }
  }

  private Properties buildProperties(Map.Entry<String, List<ITestResult>> result) {
    Properties attributes = new Properties();
    String className = result.getKey();
    if (config.isSplitClassAndPackageNames()) {
      int dot = className.lastIndexOf('.');
      attributes.setProperty(
          XMLReporterConfig.ATTR_NAME, dot > -1 ? className.substring(dot + 1) : className);
      attributes.setProperty(
          XMLReporterConfig.ATTR_PACKAGE, dot > -1 ? className.substring(0, dot) : "[default]");
    } else {
      attributes.setProperty(XMLReporterConfig.ATTR_NAME, className);
    }
    return attributes;
  }

  private Map<String, List<ITestResult>> buildTestClassGroups(Set<ITestResult> testResults) {
    Map<String, List<ITestResult>> map = new HashMap<>();
    for (ITestResult result : testResults) {
      String className = result.getTestClass().getName();
      List<ITestResult> list = map.computeIfAbsent(className, k -> new ArrayList<>());
      list.add(result);
    }
    return map;
  }

  private void addTestResult(XMLStringBuffer xmlBuffer, ITestResult testResult) {
    Properties attribs = getTestResultAttributes(testResult);
    attribs.setProperty(XMLReporterConfig.ATTR_STATUS, getStatusString(testResult.getStatus()));
    if (testResult.wasRetried()) {
      attribs.setProperty(XMLReporterConfig.ATTR_RETRIED, "true");
    }
    xmlBuffer.push(XMLReporterConfig.TAG_TEST_METHOD, attribs);
    addTestMethodParams(xmlBuffer, testResult);
    addTestResultException(xmlBuffer, testResult);
    addTestResultOutput(xmlBuffer, testResult);
    if (config.isGenerateTestResultAttributes()) {
      addTestResultAttributes(xmlBuffer, testResult);
    }
    addTestMethodCustomAttributes(xmlBuffer, testResult);
    customizer.addCustomTagsFor(xmlBuffer, testResult);
    xmlBuffer.pop();
  }

  private String getStatusString(int testResultStatus) {
    switch (testResultStatus) {
      case ITestResult.SUCCESS:
        return "PASS";
      case ITestResult.FAILURE:
        return "FAIL";
      case ITestResult.SKIP:
        return "SKIP";
      case ITestResult.SUCCESS_PERCENTAGE_FAILURE:
        return "SUCCESS_PERCENTAGE_FAILURE";
      default:
        throw new AssertionError("Unexpected value: " + testResultStatus);
    }
  }

  private Properties getTestResultAttributes(ITestResult testResult) {
    Properties attributes = new Properties();
    ITestNGMethod method = testResult.getMethod();
    if (!method.isTest()) {
      attributes.setProperty(XMLReporterConfig.ATTR_IS_CONFIG, "true");
    }
    attributes.setProperty(XMLReporterConfig.ATTR_NAME, method.getMethodName());
    String testInstanceName = testResult.getTestName();
    if (null != testInstanceName) {
      attributes.setProperty(XMLReporterConfig.ATTR_TEST_INSTANCE_NAME, testInstanceName);
    }
    String description = method.getDescription();
    if (!Utils.isStringEmpty(description)) {
      attributes.setProperty(XMLReporterConfig.ATTR_DESC, description);
    }

    attributes.setProperty(XMLReporterConfig.ATTR_METHOD_SIG, removeClassName(method.toString()));

    String startTime =
        AbstractXmlReporter.formatTimestamp(
            testResult.getStartMillis(), config.getTimestampFormat());
    String endTime =
        AbstractXmlReporter.formatTimestamp(testResult.getEndMillis(), config.getTimestampFormat());
    attributes.setProperty(XMLReporterConfig.ATTR_STARTED_AT, startTime);
    attributes.setProperty(XMLReporterConfig.ATTR_FINISHED_AT, endTime);
    long duration = testResult.getEndMillis() - testResult.getStartMillis();
    String strDuration = Long.toString(duration);
    attributes.setProperty(XMLReporterConfig.ATTR_DURATION_MS, strDuration);

    if (config.isGenerateGroupsAttribute()) {
      String groupNamesStr = Utils.arrayToString(method.getGroups());
      if (!Utils.isStringEmpty(groupNamesStr)) {
        attributes.setProperty(XMLReporterConfig.ATTR_GROUPS, groupNamesStr);
      }
    }

    if (config.isGenerateDependsOnMethods()) {
      String dependsOnStr = Utils.arrayToString(method.getMethodsDependedUpon());
      if (!Utils.isStringEmpty(dependsOnStr)) {
        attributes.setProperty(XMLReporterConfig.ATTR_DEPENDS_ON_METHODS, dependsOnStr);
      }
    }

    if (config.isGenerateDependsOnGroups()) {
      String dependsOnStr = Utils.arrayToString(method.getGroupsDependedUpon());
      if (!Utils.isStringEmpty(dependsOnStr)) {
        attributes.setProperty(XMLReporterConfig.ATTR_DEPENDS_ON_GROUPS, dependsOnStr);
      }
    }

    IDataProviderMethod dp = method.getDataProviderMethod();
    if (dp != null) {
      String dataProvider = dp.getName();
      if (!Strings.isNullOrEmpty(dataProvider)) {
        attributes.setProperty(XMLReporterConfig.ATTR_DATA_PROVIDER, dataProvider);
      }
    }

    return attributes;
  }

  private String removeClassName(String methodSignature) {
    int firstParanthesisPos = methodSignature.indexOf("(");
    int dotAferClassPos = methodSignature.substring(0, firstParanthesisPos).lastIndexOf(".");
    return methodSignature.substring(dotAferClassPos + 1);
  }

  /**
   * Writes a {@code <params>} element with the values that the invocation ran with, when there are
   * any. When TestNG holds a snapshot of the invocation, it writes the values as they were when the
   * invocation started. TestNG writes the report after all invocations end. By then, a test can
   * have changed its values. A data provider can also give the same mutable row to each invocation.
   * See {@link ParameterSnapshots#reportedParametersOf(ParameterSnapshots, ITestResult)} for a
   * result without a snapshot.
   *
   * @param xmlBuffer the buffer to write to.
   * @param testResult the result of the invocation.
   */
  public void addTestMethodParams(XMLStringBuffer xmlBuffer, ITestResult testResult) {
    ParameterSnapshot snapshot = ParameterSnapshots.reportedParametersOf(testResult);
    if (snapshot == null) {
      return;
    }
    List<ParameterValue> values = snapshot.values();
    // Empty when the number of values differs from the number of parameters of the method. See
    // ParameterSnapshot#hasCountMismatch(). Then this method writes no <params> element.
    if (values.isEmpty()) {
      return;
    }
    xmlBuffer.push(XMLReporterConfig.TAG_PARAMS);
    for (int i = 0; i < values.size(); i++) {
      addParameter(xmlBuffer, values.get(i), i);
    }
    xmlBuffer.pop();
  }

  private void addParameter(XMLStringBuffer xmlBuffer, ParameterValue parameter, int i) {
    Properties attrs = new Properties();
    attrs.setProperty(XMLReporterConfig.ATTR_INDEX, String.valueOf(i));
    xmlBuffer.push(XMLReporterConfig.TAG_PARAM, attrs);
    if (parameter.isNull()) {
      Properties valueAttrs = new Properties();
      valueAttrs.setProperty(XMLReporterConfig.ATTR_IS_NULL, "true");
      xmlBuffer.addEmptyElement(XMLReporterConfig.TAG_PARAM_VALUE, valueAttrs);
    } else {
      xmlBuffer.addCDATAElement(XMLReporterConfig.TAG_PARAM_VALUE, parameter.value());
    }
    xmlBuffer.pop();
  }

  private void addTestResultException(XMLStringBuffer xmlBuffer, ITestResult testResult) {
    Throwable exception = testResult.getThrowable();
    if (exception != null) {
      Properties exceptionAttrs = new Properties();
      exceptionAttrs.setProperty(XMLReporterConfig.ATTR_CLASS, exception.getClass().getName());
      xmlBuffer.push(XMLReporterConfig.TAG_EXCEPTION, exceptionAttrs);

      if (!Utils.isStringEmpty(exception.getMessage())) {
        xmlBuffer.push(XMLReporterConfig.TAG_MESSAGE);
        xmlBuffer.addCDATA(exception.getMessage());
        xmlBuffer.pop();
      }

      XMLReporterConfig.StackTraceLevels level = calculateStackTraceLevels(testResult);
      if (level == XMLReporterConfig.StackTraceLevels.SHORT
          || level == XMLReporterConfig.StackTraceLevels.BOTH) {
        xmlBuffer.push(XMLReporterConfig.TAG_SHORT_STACKTRACE);
        xmlBuffer.addCDATA(Utils.shortStackTrace(exception, false));
        xmlBuffer.pop();
      }
      if (level == XMLReporterConfig.StackTraceLevels.FULL
          || level == XMLReporterConfig.StackTraceLevels.BOTH) {
        xmlBuffer.push(XMLReporterConfig.TAG_FULL_STACKTRACE);
        xmlBuffer.addCDATA(Utils.longStackTrace(exception, false));
        xmlBuffer.pop();
      }

      xmlBuffer.pop();
    }
  }

  private XMLReporterConfig.StackTraceLevels calculateStackTraceLevels(ITestResult testResult) {
    XMLReporterConfig.StackTraceLevels stackTraceoutputMethod = config.getStackTraceOutput();
    if (testResult.isSuccess()) {
      stackTraceoutputMethod = config.getStackTraceOutputLevelForPassedTests();
    }
    return stackTraceoutputMethod;
  }

  private void addTestResultOutput(XMLStringBuffer xmlBuffer, ITestResult testResult) {
    // TODO: Cosmin - maybe a <line> element isn't indicated for each line
    xmlBuffer.push(XMLReporterConfig.TAG_REPORTER_OUTPUT);
    List<String> output = Reporter.getOutput(testResult);
    for (String line : output) {
      if (line != null) {
        xmlBuffer.push(XMLReporterConfig.TAG_LINE);
        xmlBuffer.addCDATA(line);
        xmlBuffer.pop();
      }
    }
    xmlBuffer.pop();
  }

  private void addTestResultAttributes(XMLStringBuffer xmlBuffer, ITestResult testResult) {
    if (testResult.getAttributeNames() != null && !testResult.getAttributeNames().isEmpty()) {
      xmlBuffer.push(XMLReporterConfig.TAG_ATTRIBUTES);
      for (String attrName : testResult.getAttributeNames()) {
        if (attrName == null) {
          continue;
        }
        Object attrValue = testResult.getAttribute(attrName);

        Properties attributeAttrs = new Properties();
        attributeAttrs.setProperty(XMLReporterConfig.ATTR_NAME, attrName);
        if (attrValue == null) {
          attributeAttrs.setProperty(XMLReporterConfig.ATTR_IS_NULL, "true");
          xmlBuffer.addEmptyElement(XMLReporterConfig.TAG_ATTRIBUTE, attributeAttrs);
        } else {
          xmlBuffer.push(XMLReporterConfig.TAG_ATTRIBUTE, attributeAttrs);
          xmlBuffer.addCDATA(attrValue.toString());
          xmlBuffer.pop();
        }
      }
      xmlBuffer.pop();
    }
  }

  private void addTestMethodCustomAttributes(XMLStringBuffer xmlBuffer, ITestResult testResult) {
    CustomAttribute[] attributes = testResult.getMethod().getAttributes();
    if (attributes == null || attributes.length == 0) {
      return;
    }
    xmlBuffer.push(XMLReporterConfig.TAG_CUSTOM_ATTRIBUTES);
    for (CustomAttribute attribute : attributes) {
      xmlBuffer.push(XMLReporterConfig.TAG_CUSTOM_ATTRIBUTE);
      Properties properties = new Properties();
      properties.setProperty(XMLReporterConfig.TAG_CUSTOM_ATTRIBUTE_VALUE, attribute.name());
      xmlBuffer.push(XMLReporterConfig.TAG_CUSTOM_ATTRIBUTE_NAME, properties);
      xmlBuffer.pop();
      xmlBuffer.push(XMLReporterConfig.TAG_CUSTOM_ATTRIBUTE_VALUE);
      xmlBuffer.addCDATA(Arrays.toString(attribute.values()));
      xmlBuffer.pop();
      xmlBuffer.pop();
    }
    xmlBuffer.pop();
  }
}
