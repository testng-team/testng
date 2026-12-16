package org.testng.reporters;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.testng.IReporter;
import org.testng.ISuite;
import org.testng.ISuiteResult;
import org.testng.ITestClass;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.collections.Lists;
import org.testng.internal.BaseTestMethod;
import org.testng.internal.ConstructorOrMethod;
import org.testng.internal.LiteWeightTestNGMethod;
import org.testng.internal.MethodHelper;
import org.testng.internal.MethodSorting;
import org.testng.internal.RuntimeBehavior;
import org.testng.internal.Utils;
import org.testng.internal.reporters.ReportPathResolver;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlInclude;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

/**
 * Writes {@code testng-failed.xml} for each suite that has failed or skipped tests to run again.
 * The file is a suite that runs those tests again, with the methods that they need. TestNG writes
 * the file to the output directory of the suite, and then, once the file of every suite is written,
 * to the output directory of the run. When more than one suite has such tests, the file in the
 * output directory of the run is a suite whose suite-files point at the file of each of them. When
 * TestNG cannot write one of those files or its path, or two of those suites write the same file,
 * it removes the file in the output directory of the run and logs an error. When that file is also
 * the file of one of those suites, TestNG writes that suite to it and logs an error. When the file
 * of a suite fails, TestNG removes the file in the output directory of the run, unless it is the
 * file of one suite before it (GITHUB-3825).
 *
 * @author <a href="mailto:cedric@beust.com">Cedric Beust</a>
 * @author <a href='mailto:the_mindstorm[at]evolva[dot]ro'>Alexandru Popescu</a>
 */
public class FailedReporter implements IReporter {
  /** The name of the file that this reporter writes. */
  public static final String TESTNG_FAILED_XML = "testng-failed.xml";

  private @Nullable XmlSuite m_xmlSuite;
  private final Map<String, Map<Object, MethodInvocationKey>> keyCache = new ConcurrentHashMap<>();
  private final List<Map.Entry<Path, String>> failedSuiteFiles = new ArrayList<>();
  private boolean generatingReport;

  /** Creates the reporter. */
  public FailedReporter() {}

  /**
   * Creates the reporter. The reporter does not use the suite: {@link #generateFailureSuite}
   * replaces it with the copy that it makes.
   *
   * @param xmlSuite the suite.
   */
  @SuppressWarnings("unused")
  public FailedReporter(XmlSuite xmlSuite) {
    m_xmlSuite = xmlSuite;
  }

  @Override
  public void generateReport(
      List<XmlSuite> xmlSuites, List<ISuite> suites, String outputDirectory) {
    failedSuiteFiles.clear();
    generatingReport = true;
    try {
      for (ISuite suite : suites) {
        generateFailureSuite(suite.getXmlSuite(), suite, outputDirectory);
      }
    } catch (RuntimeException e) {
      File merged = new File(outputDirectory, TESTNG_FAILED_XML);
      Path file = realPath(merged.toPath().toAbsolutePath());
      List<Map.Entry<Path, String>> owners =
          failedSuiteFiles.stream()
              .filter(it -> realPath(it.getKey()).equals(file))
              .collect(Collectors.toList());
      if (owners.size() != 1 || !isWritten(merged.toPath(), owners.get(0).getValue())) {
        boolean ignored = merged.delete();
      }
      throw e;
    } finally {
      generatingReport = false;
    }
    if (failedSuiteFiles.isEmpty()) {
      return;
    }
    if (failedSuiteFiles.size() == 1) {
      writeOutputDirectoryFile(outputDirectory, failedSuiteFiles.get(0).getValue());
      return;
    }
    List<Path> files =
        failedSuiteFiles.stream().map(it -> realPath(it.getKey())).collect(Collectors.toList());
    List<Path> shared =
        files.stream()
            .filter(it -> Collections.frequency(files, it) > 1)
            .distinct()
            .collect(Collectors.toList());
    List<Path> unwritten =
        failedSuiteFiles.stream()
            .filter(it -> !isWritten(it.getKey(), it.getValue()))
            .map(Map.Entry::getKey)
            .collect(Collectors.toList());
    File merged = new File(outputDirectory, TESTNG_FAILED_XML);
    int owner = files.indexOf(realPath(merged.toPath().toAbsolutePath()));
    if (owner >= 0 && !shared.contains(files.get(owner))) {
      String xml = failedSuiteFiles.get(owner).getValue();
      if (!isWritten(merged.toPath(), xml)) {
        Utils.writeUtf8File(outputDirectory, TESTNG_FAILED_XML, xml);
      }
      if (isWritten(merged.toPath(), xml)) {
        Utils.error(merged + " is also the file of a failed suite, so it holds only that suite");
      } else {
        boolean ignored = merged.delete();
        Utils.error("Could not write " + merged + (merged.exists() ? "" : ", so it was removed"));
      }
      return;
    }
    if (!shared.isEmpty() || !unwritten.isEmpty()) {
      boolean ignored = merged.delete();
      Utils.error(
          (shared.isEmpty()
                  ? "Could not write " + unwritten
                  : "More than one failed suite writes " + shared)
              + ", so "
              + merged
              + (merged.exists() ? " holds only some of the failed suites" : " was removed"));
      return;
    }
    Path root = realPath(Paths.get(outputDirectory).toAbsolutePath());
    List<String> suiteFiles =
        files.stream()
            .map(
                it ->
                    it.startsWith(root)
                        ? root.relativize(it).toString().replace(File.separatorChar, '/')
                        : it.toString())
            .collect(Collectors.toList());
    List<String> unnamed =
        suiteFiles.stream()
            .filter(
                it ->
                    !it.equals(Utils.escapeUnicode(it))
                        || it.chars().anyMatch(c -> c < ' ' && c != '\t' && c != '\n' && c != '\r'))
            .collect(Collectors.toList());
    if (!unnamed.isEmpty()) {
      boolean ignored = merged.delete();
      Utils.error(
          merged
              + " cannot hold the path of "
              + unnamed
              + (merged.exists() ? "" : ", so it was removed"));
      return;
    }
    XmlSuite failedSuites = new XmlSuite();
    failedSuites.setName("Failed suites");
    failedSuites.setSuiteFiles(suiteFiles);
    writeOutputDirectoryFile(outputDirectory, failedSuites.toXml());
  }

  private static void writeOutputDirectoryFile(String outputDirectory, String xml) {
    File merged = new File(outputDirectory, TESTNG_FAILED_XML);
    Utils.writeUtf8File(outputDirectory, TESTNG_FAILED_XML, xml);
    if (!isWritten(merged.toPath(), xml)) {
      boolean ignored = merged.delete();
      Utils.error("Could not write " + merged + (merged.exists() ? "" : ", so it was removed"));
    }
  }

  private static Path realPath(Path path) {
    try {
      return path.toRealPath();
    } catch (IOException e) {
      return path;
    }
  }

  private static boolean isWritten(Path file, String xml) {
    try {
      return Files.isRegularFile(file) && Files.readString(file).equals(Utils.escapeUnicode(xml));
    } catch (IOException e) {
      return false;
    }
  }

  /**
   * Writes {@code testng-failed.xml} for one suite, to the output directory of the suite and to the
   * output directory of the run. The file holds a copy of the suite, with a {@code <test>} for each
   * test that has failed or skipped test methods to run again. When there is no such test, it
   * writes nothing. When {@link #generateReport} calls it, it writes only to the output directory
   * of the suite, and {@link #generateReport} writes the file in the output directory of the run.
   *
   * @param xmlSuite the XML of the suite.
   * @param suite the suite.
   * @param outputDir the output directory of the run.
   */
  protected void generateFailureSuite(XmlSuite xmlSuite, ISuite suite, String outputDir) {
    XmlSuite failedSuite = xmlSuite.shallowCopy();
    failedSuite.setName("Failed suite [" + xmlSuite.getName() + "]");
    m_xmlSuite = failedSuite;

    Map<String, ISuiteResult> results = suite.getResults();

    for (Map.Entry<String, ISuiteResult> entry : results.entrySet()) {
      ISuiteResult suiteResult = entry.getValue();
      ITestContext testContext = suiteResult.getTestContext();

      boolean shouldWriteIntoFile = generateXmlTest(testContext);
      XmlTest current = testContext.getCurrentXmlTest();
      failedSuite
          .getTests()
          .removeIf(it -> !shouldWriteIntoFile && it.getName().equals(current.getName()));
      clearKeyCache(testContext);
    }

    if (null != failedSuite.getTests() && !failedSuite.getTests().isEmpty()) {
      if (xmlSuite.getParentSuite() != null
          && !xmlSuite.getParentSuite().getLocalListeners().isEmpty()) {
        List<String> merged =
            Lists.merge(failedSuite.getListeners(), xmlSuite.getParentSuite().getListeners());
        failedSuite.setListeners(merged);
      }
      ReportPathResolver.validateDirectory(suite.getOutputDirectory());
      String xml = failedSuite.toXml();
      if (!generatingReport) {
        Utils.writeUtf8File(outputDir, TESTNG_FAILED_XML, xml);
      }
      Utils.writeUtf8File(suite.getOutputDirectory(), TESTNG_FAILED_XML, xml);
      failedSuiteFiles.add(
          Map.entry(
              Paths.get(suite.getOutputDirectory(), TESTNG_FAILED_XML).toAbsolutePath(), xml));
    }
  }

  private void clearKeyCache(ITestContext ctx) {
    keyCache.remove(ctx.getName());
  }

  private static MethodInvocationKey key(ITestResult it) {
    ITestNGMethod method = it.getMethod();
    return new MethodInvocationKey(method, it.getParameters(), method.getCurrentInvocationCount());
  }

  private static Map<Object, MethodInvocationKey> buildMap(Set<ITestResult> passed) {
    return passed
        .parallelStream()
        .map(FailedReporter::key)
        .collect(
            Collectors.toUnmodifiableMap(Function.identity(), Function.identity(), (s1, s2) -> s1));
  }

  private boolean isFlakyTest(Set<ITestResult> passed, ITestResult result) {
    String ctxKey = Utils.requireTestContextOf(result).getName();
    MethodInvocationKey individualKey = key(result);
    return keyCache.computeIfAbsent(ctxKey, k -> buildMap(passed)).containsKey(individualKey);
  }

  private boolean generateXmlTest(ITestContext context) {
    XmlTest xmlTest = context.getCurrentXmlTest();
    Set<ITestResult> failedTests = context.getFailedTests().getAllResults();
    Set<ITestResult> skippedTests = context.getSkippedTests().getAllResults();
    // A test can have skipped tests and no failed tests. For example, a method can depend on a
    // group that does not exist.
    if (skippedTests.isEmpty() && failedTests.isEmpty()) {
      return false;
    }
    Set<ITestNGMethod> methodsToReRun = new HashSet<>();
    Set<ITestResult> passedTests = context.getPassedTests().getAllResults();

    // Collect the failed and skipped test methods, and the test methods that they depend on.
    Set<ITestResult> allTests = new HashSet<>();
    allTests.addAll(failedTests);
    allTests.addAll(skippedTests);
    ITestNGMethod[] allTestMethods = context.getAllTestMethods();
    for (ITestResult failedTest : allTests) {
      ITestNGMethod current = failedTest.getMethod();
      if (!current.isTest()) { // Skip configuration methods.
        continue;
      }
      boolean repetitiveTest = current.getInvocationCount() > 0;
      boolean isDataDriven = current.isDataDriven();
      if ((repetitiveTest || isDataDriven) && isFlakyTest(passedTests, failedTest)) {
        continue;
      }
      methodsToReRun.add(current);
      List<ITestNGMethod> methodsDependedUpon =
          MethodHelper.getMethodsDependedUpon(current, allTestMethods, MethodSorting.basedOn());

      for (ITestNGMethod m : methodsDependedUpon) {
        if (m.isTest()) {
          methodsToReRun.add(m);
        }
      }
    }

    // Go through all the test methods of the test, and keep the ones in methodsToReRun. The
    // methods are already sorted, so there is no need to sort them again.
    List<ITestNGMethod> result = new ArrayList<>();
    Set<ITestNGMethod> relevantConfigs = new HashSet<>();
    for (ITestNGMethod m : allTestMethods) {
      if (RuntimeBehavior.isMemoryFriendlyMode()) {
        // Wrap m, because it is not a LiteWeightTestNGMethod. Without this, its hashCode() and
        // equals() give different results.
        m = new LiteWeightTestNGMethod(m);
      }
      if (methodsToReRun.contains(m)) {
        result.add(m);
        getAllApplicableConfigs(relevantConfigs, Utils.requireTestClassOf(m));
        getAllGroupApplicableConfigs(context, relevantConfigs, m);
      }
    }

    if (methodsToReRun.isEmpty()) {
      return false;
    }

    Set<ITestNGMethod> upstreamConfigFailures =
        Stream.of(
                context.getFailedConfigurations().getAllMethods(),
                context.getSkippedConfigurations().getAllMethods())
            .flatMap(Collection::stream)
            .filter(FailedReporter::isNotClassLevelConfigurationMethod)
            .collect(Collectors.toSet());
    result.addAll(upstreamConfigFailures);
    result.addAll(relevantConfigs);
    createXmlTest(context, result, xmlTest);
    return true;
  }

  private static boolean isNotClassLevelConfigurationMethod(ITestNGMethod each) {
    return each.isBeforeSuiteConfiguration()
        || each.isAfterSuiteConfiguration()
        || each.isBeforeTestConfiguration()
        || each.isAfterTestConfiguration()
        || each.isBeforeGroupsConfiguration()
        || each.isAfterGroupsConfiguration();
  }

  private static void getAllApplicableConfigs(Set<ITestNGMethod> configs, ITestClass iTestClass) {
    configs.addAll(Arrays.asList(iTestClass.getBeforeSuiteMethods()));
    configs.addAll(Arrays.asList(iTestClass.getAfterSuiteMethods()));
    configs.addAll(Arrays.asList(iTestClass.getBeforeTestConfigurationMethods()));
    configs.addAll(Arrays.asList(iTestClass.getAfterTestConfigurationMethods()));
    configs.addAll(Arrays.asList(iTestClass.getBeforeTestMethods()));
    configs.addAll(Arrays.asList(iTestClass.getAfterTestMethods()));
    configs.addAll(Arrays.asList(iTestClass.getBeforeClassMethods()));
    configs.addAll(Arrays.asList(iTestClass.getAfterClassMethods()));
  }

  private static void getAllGroupApplicableConfigs(
      ITestContext context, Set<ITestNGMethod> relevantConfigs, ITestNGMethod m) {
    context.getPassedConfigurations().getAllMethods().stream()
        .filter(
            method ->
                relevantConfigs.stream()
                    .map(ITestNGMethod::getConstructorOrMethod)
                    .map(ConstructorOrMethod::requireMethod)
                    .noneMatch(
                        configMethod ->
                            method.getConstructorOrMethod().requireMethod().equals(configMethod)))
        .filter(method -> method.getGroups().length > 0)
        .filter(
            method ->
                context.getPassedTests().getAllMethods().stream()
                    .map(ITestNGMethod::getInstance)
                    .noneMatch(i -> i.equals(method.getInstance())))
        .filter(
            method ->
                Arrays.stream(m.getGroups())
                    .anyMatch(group -> Arrays.asList(method.getGroups()).contains(group)))
        .forEach(relevantConfigs::add);
  }

  /**
   * Adds a test to the failed suite, with the given methods. The test copies these settings of the
   * old test: the script, the groups, the dependencies, the parallel mode, the thread count, the
   * preserve-order and verbose settings, the instance grouping and the local parameters. It also
   * copies the time-out, when it differs from the time-out of the suite.
   */
  private void createXmlTest(
      ITestContext context, List<ITestNGMethod> methods, XmlTest srcXmlTest) {
    XmlTest xmlTest =
        new XmlTest(Objects.requireNonNull(m_xmlSuite, "No failure suite is being generated"));
    xmlTest.setName(context.getName() + "(failed)");
    xmlTest.setScript(srcXmlTest.getScript());
    xmlTest.setIncludedGroups(srcXmlTest.getIncludedGroups());
    xmlTest.setExcludedGroups(srcXmlTest.getExcludedGroups());
    // The failed suite also runs the methods that a failed method depends on through a
    // <dependencies> group. Copy the dependencies so that they still apply. Otherwise the method
    // runs in any order, also when those methods fail.
    xmlTest.setXmlDependencyGroups(new HashMap<>(srcXmlTest.getXmlDependencyGroups()));
    xmlTest.setParallel(srcXmlTest.getParallel());
    // Without these, the <test> falls back to the settings of the suite. Then the failed methods
    // run again with another thread count, order, verbosity or instance grouping.
    xmlTest.setThreadCount(srcXmlTest.getThreadCount());
    xmlTest.setPreserveOrder(srcXmlTest.getPreserveOrder());
    xmlTest.setVerbose(srcXmlTest.getVerbose());
    xmlTest.setGroupByInstances(srcXmlTest.getGroupByInstances());
    // The time-out of a <test> applies to each of its methods. Without it, a method that failed
    // because of its time-out can pass when testng-failed.xml runs it again. The copy of the suite
    // already holds the time-out of the suite.
    String timeOut = srcXmlTest.getTimeOut();
    if (timeOut != null && !timeOut.equals(srcXmlTest.getSuite().getTimeOut())) {
      xmlTest.setTimeOut(Long.parseLong(timeOut));
    }
    xmlTest.setParameters(srcXmlTest.getLocalParameters());
    List<XmlClass> xmlClasses = createXmlClasses(methods, srcXmlTest);
    xmlTest.setXmlClasses(xmlClasses);
  }

  /**
   * Groups the methods by class, and makes an {@link XmlClass} for each class.
   *
   * @param methods the methods to include.
   * @param srcXmlTest the old test.
   * @return an {@link XmlClass}, which is a {@code <class>} tag, for each class of the methods.
   */
  private List<XmlClass> createXmlClasses(List<ITestNGMethod> methods, XmlTest srcXmlTest) {
    List<XmlClass> result = new ArrayList<>();
    Map<Class<?>, Set<ITestNGMethod>> methodsMap = new HashMap<>();

    for (ITestNGMethod m : methods) {
      // Do not create a lazy @Factory instance, or wait for the thread that creates it, only to
      // read its class. A skip of the time-out can stand for such an instance. See GITHUB-3787.
      boolean instanceMissing =
          m instanceof BaseTestMethod && !((BaseTestMethod) m).isInstanceInstantiated();
      Object instances = instanceMissing ? null : m.getInstance();
      Class<?> clazz = instances == null ? m.getRealClass() : instances.getClass();
      Set<ITestNGMethod> methodList = methodsMap.computeIfAbsent(clazz, k -> new HashSet<>());
      methodList.add(m);
    }

    // Keep the parameters of each class of the old test.

    Map<String, Map<String, String>> classParameters = new HashMap<>();
    for (XmlClass c : srcXmlTest.getClasses()) {
      classParameters.put(c.getName(), c.getLocalParameters());
    }

    int index = 0;
    for (Map.Entry<Class<?>, Set<ITestNGMethod>> entry : methodsMap.entrySet()) {
      Class<?> clazz = entry.getKey();
      Set<ITestNGMethod> methodList = entry.getValue();
      // @author Borojevic
      // Check all the methods, not only the @Test methods.
      XmlClass xmlClass = new XmlClass(clazz.getName(), index++, false /* don't load classes */);

      Map<ConstructorOrMethod, List<ITestNGMethod>> group =
          methodList.stream().collect(Collectors.groupingBy(ITestNGMethod::getConstructorOrMethod));

      List<XmlInclude> groupedByMethodNames =
          group.values().stream()
              .map(each -> asXmlIncludes(each, srcXmlTest))
              .map(
                  each -> {
                    if (each.size() > 1) {
                      XmlInclude tmpMethodName = each.get(0);
                      mergeAxis(
                          each,
                          XmlInclude::getInvocationNumbers,
                          tmpMethodName::addInvocationNumbers);
                      mergeAxis(
                          each,
                          XmlInclude::getFactoryInstances,
                          tmpMethodName::addFactoryInstances);
                      return Collections.singletonList(tmpMethodName);
                    }
                    return each;
                  })
              .flatMap(Collection::stream)
              .collect(Collectors.toList());

      xmlClass.setIncludedMethods(groupedByMethodNames);
      xmlClass.setParameters(
          classParameters.getOrDefault(
              xmlClass.getName(),
              classParameters.values().stream()
                  .flatMap(map -> map.entrySet().stream())
                  .collect(
                      Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (v1, v2) -> v2))));
      result.add(xmlClass);
    }

    return result;
  }

  /**
   * Returns the local parameters of the {@code <include>} tag of a method in the old test.
   *
   * @param srcXmlTest the old test.
   * @param method the method.
   * @return the parameters, or an empty map when the old test has no {@code <include>} tag for the
   *     method.
   */
  private static Map<String, String> findMethodLocalParameters(
      XmlTest srcXmlTest, ITestNGMethod method) {
    Class<?> clazz = method.getRealClass();

    for (XmlClass c : srcXmlTest.getClasses()) {
      if (clazz == c.getSupportClass()) {
        for (XmlInclude xmlInclude : c.getIncludedMethods()) {
          if (xmlInclude.getName().equals(method.getMethodName())) {
            return xmlInclude.getLocalParameters();
          }
        }
      }
    }

    return Collections.emptyMap();
  }

  /**
   * Joins the values of one list of the {@code <include>} tags of one method. The tag that stays
   * then holds each failure of the method. The tag that stays also gets its own values again. This
   * has no effect, because both setters add the values to a set.
   */
  private static void mergeAxis(
      List<XmlInclude> group,
      Function<XmlInclude, List<Integer>> reader,
      Consumer<List<Integer>> writer) {
    writer.accept(
        new ArrayList<>(
            group.stream().map(reader).flatMap(List::stream).collect(Collectors.toSet())));
  }

  private static List<XmlInclude> asXmlIncludes(List<ITestNGMethod> methods, XmlTest srcXmlTest) {
    AtomicInteger i = new AtomicInteger(0);
    return methods.stream()
        .map(
            m -> {
              XmlInclude methodName =
                  new XmlInclude(
                      m.getMethodName(), m.getFailedInvocationNumbers(), i.getAndIncrement());
              // All the instances of a class from one factory go into one <class> tag. Without
              // this, the new suite cannot tell which instance failed.
              m.getFactoryInstance()
                  .ifPresent(
                      it ->
                          methodName.addFactoryInstances(Collections.singletonList(it.getIndex())));
              methodName.setParameters(findMethodLocalParameters(srcXmlTest, m));
              return methodName;
            })
        .collect(Collectors.toList());
  }
}
