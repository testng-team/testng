package test.failedreporter;

import static java.lang.String.format;
import static java.lang.String.join;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.assertj.core.api.Assertions.tuple;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.testng.IReporter;
import org.testng.ISuite;
import org.testng.SkipException;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.TestNGException;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.internal.thread.ThreadTimeoutException;
import org.testng.reporters.FailedReporter;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;
import org.testng.xml.internal.Parser;
import test.SimpleBaseTest;
import test.failedreporter.dependencies.XmlGroupDependencySample;
import test.failedreporter.issue1297.depend.PassDependsOnFailureSample;
import test.failedreporter.issue1297.depend_on_group.GroupDependFailureSample;
import test.failedreporter.issue1297.depend_on_group.GroupDependPassSample;
import test.failedreporter.issue1297.depend_on_test.PassDependsOnPassSample;
import test.failedreporter.issue1297.groups.GroupsPassSample;
import test.failedreporter.issue1297.groups.GroupsSampleBase;
import test.failedreporter.issue1297.inheritance.InheritanceFailureSample;
import test.failedreporter.issue1297.inheritance.InheritancePassSample;
import test.failedreporter.issue1297.straightforward.AllPassSample;
import test.failedreporter.issue1297.straightforward.FailureSample;
import test.failedreporter.issue2940.DependsOnGroupsDataProviderSample;
import test.failedreporter.issue2940.DependsOnGroupsNestedClosureSample;
import test.failedreporter.issue2940.DependsOnGroupsPassedMemberSample;
import test.failedreporter.timeout.TestTimeOutSample;

public class FailedReporterTest extends SimpleBaseTest {
  public static final String DEPENDENCY_GROUP = "failed";
  public static final String DEPENDENT_GROUP = "run";
  private File mTempDirectory;

  @BeforeMethod
  public void setUp() {
    mTempDirectory = createDirInTempDir("testng-tmp-" + System.currentTimeMillis() % 1000);
  }

  @AfterMethod
  public void tearDown() {
    deleteDir(mTempDirectory);
  }

  @Test
  public void failedAndSkippedMethodsShouldBeIncluded() {
    testFailedReporter(
        new String[] {"f1", "f2"}, "<include name=\"%s\"/>", FailedReporterSampleTest.class);
  }

  @Test
  public void failedMethodWithDataProviderShouldHaveInvocationNumbers() {
    testFailedReporter(
        new String[] {"f1"},
        "<include name=\"%s\" invocation-numbers=\"1\"/>",
        FailedReporter2SampleTest.class);
  }

  @Test(description = "github-1297")
  public void testExclusionOfPassedConfigs() {
    triggerTest(AllPassSample.class, FailureSample.class);
    String[] substitutions = new String[] {AllPassSample.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 0);
    substitutions =
        new String[] {"newTest2", "beforeClassFailureSample", "afterClassFailureSample"};
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 1);
  }

  @Test(description = "github-1297")
  public void testExclusionOfPassedConfigsAmidstInheritance() {
    triggerTest(InheritanceFailureSample.class, InheritancePassSample.class);
    String[] substitutions = new String[] {InheritancePassSample.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 0);
    substitutions =
        new String[] {
          "newTest2", "baseBeforeTest", "baseAfterClass", "baseBeforeClass", "baseBeforeMethod"
        };
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 1);
  }

  @Test(description = "github-1297")
  public void testExclusionOfPassedConfigsAmidstInheritanceIndependentOfOrder() {
    triggerTest(InheritancePassSample.class, InheritanceFailureSample.class);
    String[] substitutions = new String[] {InheritancePassSample.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 0);
    substitutions =
        new String[] {
          "newTest2", "baseBeforeTest", "baseAfterClass", "baseBeforeClass", "baseBeforeMethod"
        };
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 1);
  }

  @Test(description = "github-1297")
  public void testExclusionOfPassedConfigsInvolvingGroupsAtTestLevel() {
    triggerTest(GroupsSampleBase.class.getPackage().getName(), true, DEPENDENT_GROUP);
    String[] substitutions =
        new String[] {GroupsPassSample.class.getName(), GroupsSampleBase.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 0);
    substitutions = new String[] {"baseBeforeTest", "baseBeforeClassAlwaysRun", "newTest2"};
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 1);
  }

  @Test(description = "github-1297")
  public void testExclusionOfPassedConfigsInvolvingGroupsAtSuiteLevel() {
    triggerTest(GroupsSampleBase.class.getPackage().getName(), false, DEPENDENT_GROUP);
    String[] substitutions =
        new String[] {GroupsPassSample.class.getName(), GroupsSampleBase.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 0);
    substitutions = new String[] {"baseBeforeTest", "baseBeforeClassAlwaysRun", "newTest2"};
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 1);
  }

  @Test(description = "github-1297")
  public void testInclusionOfPassedTestsDependOnFailedPackageSuite() {
    triggerTest(PassDependsOnFailureSample.class.getPackage().getName());
    String[] substitutions = new String[] {PassDependsOnFailureSample.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 1);
    substitutions = new String[] {"newTest1", "newTest2"};
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 1);
  }

  @Test(description = "github-1297")
  public void testExclusionOfPassedTestsDependOnPassedTest() {
    triggerTest(PassDependsOnPassSample.class);
    String[] substitutions = new String[] {PassDependsOnPassSample.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 1);
    substitutions = new String[] {"test1", "test2", "dependsOnTest2"};
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 1);
    substitutions = new String[] {"dependsOnTest1"};
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 0);
  }

  @Test(description = "github-1297")
  public void testInclusionOfPassedTestsDependOnFailedClassSuite() {
    triggerTest(PassDependsOnFailureSample.class);
    String[] substitutions = new String[] {PassDependsOnFailureSample.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 1);
    substitutions = new String[] {"newTest1", "newTest2"};
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 1);
  }

  @Test(description = "github-2940")
  public void testInclusionOfPassedGroupMembersForSkippedDependsOnGroups() {
    triggerTest(DependsOnGroupsPassedMemberSample.class);
    String[] substitutions = new String[] {DependsOnGroupsPassedMemberSample.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 1);
    substitutions = new String[] {"passedMember", "failedMember", "skippedDependent"};
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 1);
  }

  @Test(description = "github-2940")
  public void testRerunOfDataProviderDependsOnGroups() {
    DependsOnGroupsDataProviderSample.remainingFailures.set(1);
    triggerTest(DependsOnGroupsDataProviderSample.class);
    String[] substitutions = new String[] {DependsOnGroupsDataProviderSample.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 1);
    substitutions = new String[] {"test1", "test2", "test3"};
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 1);

    TestListenerAdapter tla = rerunFailedXml();
    assertTestResultsEqual(tla.getPassedTests(), Arrays.asList("test1", "test2", "test3"));
    assertThat(tla.getFailedTests()).isEmpty();
    assertThat(tla.getSkippedTests()).isEmpty();
  }

  @Test(description = "github-2940")
  public void testRerunOfNestedGroupMemberDependencies() {
    DependsOnGroupsNestedClosureSample.remainingFailures.set(1);
    triggerTest(DependsOnGroupsNestedClosureSample.class);
    String[] substitutions = new String[] {DependsOnGroupsNestedClosureSample.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 1);
    substitutions =
        new String[] {"baseSetup", "setup", "passedMember", "failedMember", "skippedDependent"};
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 1);

    TestListenerAdapter tla = rerunFailedXml();
    assertTestResultsEqual(
        tla.getPassedTests(),
        Arrays.asList("baseSetup", "setup", "passedMember", "failedMember", "skippedDependent"));
    assertThat(tla.getFailedTests()).isEmpty();
    assertThat(tla.getSkippedTests()).isEmpty();
  }

  @Test
  public void testRerunOfATimedOutMethodKeepsTheTimeOutOfItsTest() {
    XmlSuite suite = createXmlSuite("timeout_suite");
    XmlTest xmlTest = createXmlTest(suite, "timeout_test", TestTimeOutSample.class);
    xmlTest.setTimeOut(200);
    TestNG tng = create(mTempDirectory.toPath(), suite);
    tng.setUseDefaultListeners(true);
    tng.run();
    runAssertions(mTempDirectory, new String[] {"200"}, "time-out=\"%s\"");

    TestListenerAdapter tla = rerunFailedXml();
    assertTestResultsEqual(tla.getFailedTests(), Collections.singletonList("slow"));
    assertThat(tla.getFailedTests().get(0).getThrowable())
        .isInstanceOf(ThreadTimeoutException.class);
    assertThat(tla.getPassedTests()).isEmpty();
  }

  @Test
  public void testRerunOfAMethodKeepsTheGroupDependenciesOfItsTest() throws IOException {
    XmlSuite suite = createXmlSuite("dependencies_suite");
    XmlTest xmlTest = createXmlTest(suite, "dependencies_test", XmlGroupDependencySample.class);
    xmlTest.addXmlDependencyGroup("run", "setup");
    TestNG tng = create(mTempDirectory.toPath(), suite);
    tng.setUseDefaultListeners(true);
    tng.run();
    List<XmlSuite> failed =
        new Parser(new File(mTempDirectory, "testng-failed.xml").getAbsolutePath()).parseToList();
    assertThat(failed).hasSize(1);
    assertThat(failed.get(0).getTests()).hasSize(1);
    assertThat(failed.get(0).getTests().get(0).getXmlDependencyGroups())
        .containsExactly(entry("run", "setup"));

    // The method that depends on the failed one is skipped again, not run.
    TestListenerAdapter tla = rerunFailedXml();
    assertTestResultsEqual(tla.getFailedTests(), Collections.singletonList("setup"));
    assertTestResultsEqual(tla.getSkippedTests(), Collections.singletonList("run"));
    assertThat(tla.getPassedTests()).isEmpty();
  }

  @Test(description = "GITHUB-3826")
  public void testRerunOfAMethodKeepsTheSettingsOfItsTest() throws IOException {
    XmlSuite suite = createXmlSuite("settings_suite");
    XmlTest xmlTest = createXmlTest(suite, "settings_test", FailureSample.class);
    xmlTest.setParallel(XmlSuite.ParallelMode.METHODS);
    xmlTest.setThreadCount(7);
    xmlTest.setPreserveOrder(false);
    xmlTest.setVerbose(2);
    xmlTest.setGroupByInstances(true);
    TestNG tng = create(mTempDirectory.toPath(), suite);
    tng.setUseDefaultListeners(true);
    tng.run();
    List<XmlSuite> failed =
        new Parser(new File(mTempDirectory, "testng-failed.xml").getAbsolutePath()).parseToList();
    assertThat(failed).hasSize(1);
    assertThat(failed.get(0).getTests()).hasSize(1);
    XmlTest failedTest = failed.get(0).getTests().get(0);
    assertThat(failedTest.getParallel()).isEqualTo(XmlSuite.ParallelMode.METHODS);
    assertThat(failedTest.getThreadCount()).isEqualTo(7);
    assertThat(failedTest.getPreserveOrder()).isFalse();
    assertThat(failedTest.getVerbose()).isEqualTo(2);
    assertThat(failedTest.getGroupByInstances()).isTrue();
  }

  @Test(description = "GITHUB-3825")
  public void testRerunOfTheOutputDirectoryFileCoversEveryFailedSuite() throws IOException {
    XmlSuite first = createXmlSuite("first");
    createXmlTest(first, "first_test", FailedReporterSampleTest.class);
    XmlSuite second = createXmlSuite("second");
    createXmlTest(second, "second_test", FailedReporter2SampleTest.class);
    TestNG tng = create(mTempDirectory.toPath(), first, second);
    tng.setUseDefaultListeners(true);
    tng.run();
    List<XmlSuite> failed =
        new Parser(new File(mTempDirectory, "testng-failed.xml").getAbsolutePath()).parseToList();
    assertThat(failed).extracting(XmlSuite::getName).containsExactly("Failed suites");
    assertThat(failed.get(0).getChildSuites())
        .extracting(XmlSuite::getName)
        .containsExactly("Failed suite [first]", "Failed suite [second]");

    TestListenerAdapter tla = rerunFailedXml();
    assertThat(tla.getFailedTests())
        .extracting(it -> it.getTestClass().getRealClass(), it -> it.getMethod().getMethodName())
        .containsExactlyInAnyOrder(
            tuple(FailedReporterSampleTest.class, "f2"),
            tuple(FailedReporter2SampleTest.class, "f1"));
    assertThat(tla.getSkippedTests())
        .extracting(it -> it.getTestClass().getRealClass(), it -> it.getMethod().getMethodName())
        .containsExactly(tuple(FailedReporterSampleTest.class, "f1"));
    assertThat(tla.getPassedTests()).isEmpty();
  }

  @Test(description = "GITHUB-3825")
  public void testOutputDirectoryFileIsRemovedWhenASuiteFileIsNotWritten() {
    assertThat(new File(mTempDirectory, "first/testng-failed.xml/blocked").mkdirs()).isTrue();
    XmlSuite first = createXmlSuite("first");
    createXmlTest(first, "first_test", FailedReporterSampleTest.class);
    XmlSuite second = createXmlSuite("second");
    createXmlTest(second, "second_test", FailedReporter2SampleTest.class);
    TestNG tng = create(mTempDirectory.toPath(), first, second);
    tng.setUseDefaultListeners(true);
    tng.run();
    assertThat(new File(mTempDirectory, "second/testng-failed.xml")).isFile();
    assertThat(new File(mTempDirectory, "testng-failed.xml")).doesNotExist();
  }

  @Test(description = "GITHUB-3825")
  public void testOutputDirectoryFileOfASingleFailedSuiteIsNotLeftWhenItIsNotWritten() {
    assertThat(new File(mTempDirectory, "testng-failed.xml/blocked").mkdirs()).isTrue();
    XmlSuite first = createXmlSuite("first");
    createXmlTest(first, "first_test", FailedReporterSampleTest.class);
    TestNG tng = create(mTempDirectory.toPath(), first);
    tng.setUseDefaultListeners(true);
    tng.run();
    assertThat(new File(mTempDirectory, "first/testng-failed.xml")).isFile();
    assertThat(new File(mTempDirectory, "testng-failed.xml")).isDirectory();
  }

  @DataProvider
  public Object[][] outputDirectoriesOfARunWithAnInvalidSuiteDirectory() {
    return new Object[][] {{"", "none"}, {"", "file"}, {"", "link"}, {"first", "file"}};
  }

  @Test(
      description = "GITHUB-3825",
      dataProvider = "outputDirectoriesOfARunWithAnInvalidSuiteDirectory")
  public void testOutputDirectoryFileIsNotWrittenWhenASuiteDirectoryIsInvalid(
      String outputDirectory, String previousFile) throws IOException {
    File run = new File(mTempDirectory, "run");
    File root = new File(run, outputDirectory);
    Path previous = mTempDirectory.toPath().resolve("previous.xml");
    if (!"none".equals(previousFile)) {
      Files.createDirectories(root.toPath());
      Files.writeString(previous, createXmlSuite("previous").toXml());
    }
    if ("file".equals(previousFile)) {
      Files.copy(previous, root.toPath().resolve("testng-failed.xml"));
    } else if ("link".equals(previousFile)) {
      try {
        Files.createSymbolicLink(root.toPath().resolve("testng-failed.xml"), previous);
      } catch (IOException | UnsupportedOperationException | SecurityException unavailable) {
        throw new SkipException("Symbolic links are unavailable on this filesystem", unavailable);
      }
    }
    File notADirectory = new File(mTempDirectory, "not-a-directory");
    assertThat(notADirectory.createNewFile()).isTrue();
    XmlSuite first = createXmlSuite("first");
    createXmlTest(first, "first_test", FailedReporterSampleTest.class);
    XmlSuite second = createXmlSuite("second");
    createXmlTest(second, "second_test", FailedReporter2SampleTest.class);
    TestNG tng = create(run.toPath(), first, second);
    List<RuntimeException> errors = new ArrayList<>();
    tng.addListener(
        new IReporter() {
          @Override
          public void generateReport(
              List<XmlSuite> xmlSuites, List<ISuite> suites, String outputDirectory) {
            List<ISuite> invalid = new ArrayList<>();
            for (ISuite suite : suites) {
              invalid.add(
                  (ISuite)
                      Proxy.newProxyInstance(
                          ISuite.class.getClassLoader(),
                          new Class<?>[] {ISuite.class},
                          (proxy, method, args) ->
                              "getOutputDirectory".equals(method.getName())
                                      && "second".equals(suite.getName())
                                  ? notADirectory.getAbsolutePath()
                                  : method.invoke(suite, args)));
            }
            try {
              new FailedReporter().generateReport(xmlSuites, invalid, root.getAbsolutePath());
            } catch (RuntimeException e) {
              errors.add(e);
            }
          }
        });
    tng.run();
    assertThat(errors)
        .singleElement()
        .isInstanceOf(TestNGException.class)
        .extracting(Throwable::getMessage)
        .asString()
        .contains("Report directory is not a directory");
    assertThat(new File(run, "first/testng-failed.xml")).isFile();
    if (outputDirectory.isEmpty()) {
      assertThat(root.toPath().resolve("testng-failed.xml")).doesNotExist();
      if (!"none".equals(previousFile)) {
        assertThat(previous).isRegularFile();
      }
    } else {
      List<XmlSuite> failed =
          new Parser(new File(root, "testng-failed.xml").getAbsolutePath()).parseToList();
      assertThat(failed).extracting(XmlSuite::getName).containsExactly("Failed suite [first]");
    }
  }

  @Test(description = "GITHUB-3825")
  public void testGenerateFailureSuiteOutsideOfGenerateReportWritesTheOutputDirectoryFile()
      throws IOException {
    File run = new File(mTempDirectory, "run");
    File elsewhere = new File(mTempDirectory, "elsewhere");
    XmlSuite first = createXmlSuite("first");
    createXmlTest(first, "first_test", FailedReporterSampleTest.class);
    TestNG tng = create(run.toPath(), first);
    tng.addListener(
        new IReporter() {
          @Override
          public void generateReport(
              List<XmlSuite> xmlSuites, List<ISuite> suites, String outputDirectory) {
            new FailedReporter() {
              @Override
              public void generateReport(
                  List<XmlSuite> xmlSuites, List<ISuite> suites, String outputDirectory) {
                for (ISuite suite : suites) {
                  generateFailureSuite(suite.getXmlSuite(), suite, outputDirectory);
                }
              }
            }.generateReport(xmlSuites, suites, elsewhere.getAbsolutePath());
          }
        });
    tng.run();
    List<XmlSuite> failed =
        new Parser(new File(elsewhere, "testng-failed.xml").getAbsolutePath()).parseToList();
    assertThat(failed).extracting(XmlSuite::getName).containsExactly("Failed suite [first]");
    assertThat(new File(run, "first/testng-failed.xml")).isFile();
  }

  @Test(description = "GITHUB-3825")
  public void testOutputDirectoryFilePointsAtSuiteFilesOutsideOfIt() throws IOException {
    File run = new File(mTempDirectory, "run");
    File elsewhere = new File(mTempDirectory, "elsewhere");
    XmlSuite first = createXmlSuite("first");
    createXmlTest(first, "first_test", FailedReporterSampleTest.class);
    XmlSuite second = createXmlSuite("second");
    createXmlTest(second, "second_test", FailedReporter2SampleTest.class);
    TestNG tng = create(run.toPath(), first, second);
    tng.addListener(
        new IReporter() {
          @Override
          public void generateReport(
              List<XmlSuite> xmlSuites, List<ISuite> suites, String outputDirectory) {
            new FailedReporter().generateReport(xmlSuites, suites, elsewhere.getAbsolutePath());
          }
        });
    tng.run();
    if (File.separatorChar == '/') {
      Path firstFile = run.toPath().resolve("first/testng-failed.xml").toRealPath();
      Path decoy = new File(elsewhere, firstFile.toString()).toPath();
      Files.createDirectories(decoy.getParent());
      Files.copy(run.toPath().resolve("second/testng-failed.xml"), decoy);
    }
    List<XmlSuite> failed =
        new Parser(new File(elsewhere, "testng-failed.xml").getAbsolutePath()).parseToList();
    assertThat(failed.get(0).getSuiteFiles())
        .containsExactly(
            run.toPath().resolve("first/testng-failed.xml").toRealPath().toString(),
            run.toPath().resolve("second/testng-failed.xml").toRealPath().toString());
    assertThat(failed.get(0).getChildSuites())
        .extracting(XmlSuite::getName)
        .containsExactly("Failed suite [first]", "Failed suite [second]");
  }

  @DataProvider
  public Object[][] charactersInASuiteFilePath() {
    return new Object[][] {{"\u0378", false}, {"\u0001", false}, {"\t", true}};
  }

  @Test(description = "GITHUB-3825", dataProvider = "charactersInASuiteFilePath")
  public void testOutputDirectoryFileIsWrittenOnlyWhenItCanHoldTheSuiteFilePaths(
      String character, boolean canHold) throws IOException {
    Path run;
    try {
      run = Files.createDirectories(mTempDirectory.toPath().resolve("run" + character));
    } catch (IOException | InvalidPathException unavailable) {
      throw new SkipException("This filesystem cannot name the directory", unavailable);
    }
    if (!run.toRealPath().toString().contains(character)) {
      throw new SkipException("This filesystem does not keep the character in the directory name");
    }
    File elsewhere = new File(mTempDirectory, "elsewhere");
    XmlSuite first = createXmlSuite("first");
    createXmlTest(first, "first_test", FailedReporterSampleTest.class);
    XmlSuite second = createXmlSuite("second");
    createXmlTest(second, "second_test", FailedReporter2SampleTest.class);
    TestNG tng = create(run, first, second);
    tng.addListener(
        new IReporter() {
          @Override
          public void generateReport(
              List<XmlSuite> xmlSuites, List<ISuite> suites, String outputDirectory) {
            new FailedReporter().generateReport(xmlSuites, suites, elsewhere.getAbsolutePath());
          }
        });
    tng.run();
    assertThat(run.resolve("first/testng-failed.xml")).isRegularFile();
    if (canHold) {
      List<XmlSuite> failed =
          new Parser(new File(elsewhere, "testng-failed.xml").getAbsolutePath()).parseToList();
      assertThat(failed.get(0).getChildSuites())
          .extracting(XmlSuite::getName)
          .containsExactly("Failed suite [first]", "Failed suite [second]");
    } else {
      assertThat(new File(elsewhere, "testng-failed.xml")).doesNotExist();
    }
  }

  @Test(description = "GITHUB-3825")
  public void testOutputDirectoryThroughASymbolicLinkPointsAtTheSuiteFiles() throws IOException {
    Path actual = Files.createDirectories(mTempDirectory.toPath().resolve("actual/subdir"));
    Path alias = mTempDirectory.toPath().resolve("alias");
    try {
      Files.createSymbolicLink(alias, actual);
    } catch (IOException | UnsupportedOperationException | SecurityException unavailable) {
      throw new SkipException("Symbolic links are unavailable on this filesystem", unavailable);
    }
    XmlSuite first = createXmlSuite("first");
    createXmlTest(first, "first_test", FailedReporterSampleTest.class);
    XmlSuite second = createXmlSuite("second");
    createXmlTest(second, "second_test", FailedReporter2SampleTest.class);
    TestNG tng = create(alias.resolve("../reports"), first, second);
    tng.setUseDefaultListeners(true);
    tng.run();
    List<XmlSuite> failed =
        new Parser(new File(mTempDirectory, "actual/reports/testng-failed.xml").getAbsolutePath())
            .parseToList();
    assertThat(failed.get(0).getSuiteFiles())
        .containsExactly("first/testng-failed.xml", "second/testng-failed.xml");
  }

  @Test(description = "GITHUB-3825")
  public void testOutputDirectoryFileIsKeptWhenItIsASuiteFile() throws IOException {
    File run = new File(mTempDirectory, "run");
    XmlSuite first = createXmlSuite("first");
    createXmlTest(first, "first_test", FailedReporterSampleTest.class);
    XmlSuite second = createXmlSuite("second");
    createXmlTest(second, "second_test", FailedReporter2SampleTest.class);
    TestNG tng = create(run.toPath(), first, second);
    tng.addListener(
        new IReporter() {
          @Override
          public void generateReport(
              List<XmlSuite> xmlSuites, List<ISuite> suites, String outputDirectory) {
            new FailedReporter()
                .generateReport(xmlSuites, suites, new File(run, "first").getAbsolutePath());
          }
        });
    tng.run();
    List<XmlSuite> failed =
        new Parser(new File(run, "first/testng-failed.xml").getAbsolutePath()).parseToList();
    assertThat(failed).extracting(XmlSuite::getName).containsExactly("Failed suite [first]");
    assertThat(new File(run, "second/testng-failed.xml")).isFile();
  }

  @Test(description = "GITHUB-3825")
  public void testOutputDirectoryFileIsKeptWhenOtherSuitesShareASuiteFile() throws IOException {
    File run = new File(mTempDirectory, "run");
    File shared = new File(mTempDirectory, "shared");
    XmlSuite first = createXmlSuite("first");
    createXmlTest(first, "first_test", FailedReporterSampleTest.class);
    XmlSuite second = createXmlSuite("second");
    createXmlTest(second, "second_test", FailedReporter2SampleTest.class);
    XmlSuite third = createXmlSuite("third");
    createXmlTest(third, "third_test", FailedReporterSampleTest.class);
    TestNG tng = create(run.toPath(), first, second, third);
    tng.addListener(
        new IReporter() {
          @Override
          public void generateReport(
              List<XmlSuite> xmlSuites, List<ISuite> suites, String outputDirectory) {
            List<ISuite> sharing = new ArrayList<>();
            for (ISuite suite : suites) {
              sharing.add(
                  (ISuite)
                      Proxy.newProxyInstance(
                          ISuite.class.getClassLoader(),
                          new Class<?>[] {ISuite.class},
                          (proxy, method, args) ->
                              "getOutputDirectory".equals(method.getName())
                                      && !"first".equals(suite.getName())
                                  ? shared.getAbsolutePath()
                                  : method.invoke(suite, args)));
            }
            new FailedReporter()
                .generateReport(xmlSuites, sharing, new File(run, "first").getAbsolutePath());
          }
        });
    tng.run();
    List<XmlSuite> failed =
        new Parser(new File(run, "first/testng-failed.xml").getAbsolutePath()).parseToList();
    assertThat(failed).extracting(XmlSuite::getName).containsExactly("Failed suite [first]");
  }

  @DataProvider
  public Object[][] outputDirectoriesOfSuitesThatShareASuiteFile() {
    return new Object[][] {{"elsewhere", true}, {"shared", false}};
  }

  @Test(description = "GITHUB-3825", dataProvider = "outputDirectoriesOfSuitesThatShareASuiteFile")
  public void testOutputDirectoryFileIsRemovedWhenSuitesShareASuiteFile(
      String outputDirectory, boolean keepsSharedFile) {
    File shared = new File(mTempDirectory, "shared");
    File elsewhere = new File(mTempDirectory, outputDirectory);
    XmlSuite first = createXmlSuite("first");
    createXmlTest(first, "first_test", FailedReporterSampleTest.class);
    XmlSuite second = createXmlSuite("second");
    createXmlTest(second, "second_test", FailedReporter2SampleTest.class);
    TestNG tng = create(new File(mTempDirectory, "run").toPath(), first, second);
    tng.addListener(
        new IReporter() {
          @Override
          public void generateReport(
              List<XmlSuite> xmlSuites, List<ISuite> suites, String outputDirectory) {
            List<ISuite> sharing = new ArrayList<>();
            for (ISuite suite : suites) {
              sharing.add(
                  (ISuite)
                      Proxy.newProxyInstance(
                          ISuite.class.getClassLoader(),
                          new Class<?>[] {ISuite.class},
                          (proxy, method, args) ->
                              "getOutputDirectory".equals(method.getName())
                                  ? shared.getAbsolutePath()
                                  : method.invoke(suite, args)));
            }
            new FailedReporter().generateReport(xmlSuites, sharing, elsewhere.getAbsolutePath());
          }
        });
    tng.run();
    assertThat(new File(shared, "testng-failed.xml").isFile()).isEqualTo(keepsSharedFile);
    assertThat(new File(elsewhere, "testng-failed.xml")).doesNotExist();
  }

  @Test(description = "github-1297")
  public void testInclusionOfPassedTestsDependOnFailedGroup() {
    triggerTest(
        GroupDependPassSample.class.getPackage().getName(),
        false,
        DEPENDENT_GROUP,
        DEPENDENCY_GROUP);
    String[] substitutions = new String[] {GroupDependFailureSample.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 1);
    substitutions = new String[] {GroupDependPassSample.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 1);
    substitutions = new String[] {"baseBeforeTest", "baseBeforeClassAlwaysRun"};
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 2);
    substitutions = new String[] {"newTest1", "newTest2"};
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 1);
  }

  private void triggerTest(
      String packageName, boolean applyGroupSelectionAtTest, String... groups) {
    final XmlSuite suite = createXmlSuite("1297_suite");

    final XmlTest xmlTest = createXmlTestWithPackages(suite, "1297_test", packageName);
    if (applyGroupSelectionAtTest) {
      createXmlGroups(xmlTest, groups);
    } else {
      createXmlGroups(suite, groups);
    }
    TestNG tng = create(mTempDirectory.toPath(), suite);
    tng.setUseDefaultListeners(true);
    tng.run();
  }

  private void triggerTest(String packageName) {
    final XmlSuite suite = createXmlSuite("1297_suite");

    createXmlTestWithPackages(suite, "1297_test", packageName);
    TestNG tng = create(mTempDirectory.toPath(), suite);
    tng.setUseDefaultListeners(true);
    tng.run();
  }

  private void testFailedReporter(String[] expectedMethods, String expectedLine, Class<?>... cls) {
    triggerTest(cls);
    runAssertions(mTempDirectory, expectedMethods, expectedLine);
  }

  private void triggerTest(Class<?>... cls) {
    TestNG tng = create(mTempDirectory.toPath(), cls);
    tng.setUseDefaultListeners(true);
    tng.run();
  }

  private TestListenerAdapter rerunFailedXml() {
    File rerunDir = createDirInTempDir("testng-2940-rerun");
    try {
      TestListenerAdapter tla = new TestListenerAdapter();
      TestNG rerun = create();
      rerun.addListener(tla);
      rerun.setUseDefaultListeners(true);
      rerun.setOutputDirectory(rerunDir.getAbsolutePath());
      rerun.setTestSuites(
          Collections.singletonList(
              new File(mTempDirectory, "testng-failed.xml").getAbsolutePath()));
      rerun.run();
      return tla;
    } finally {
      deleteDir(rerunDir);
    }
  }

  static void runAssertions(File outputDir, String[] expectedMethods, String expectedLine) {
    runAssertions(outputDir, expectedMethods, expectedLine, 1);
  }

  private static void runAssertions(
      File outputDir, String[] expectedMethods, String expectedLine, int expected) {
    File failed = new File(outputDir, "testng-failed.xml");
    for (String s : expectedMethods) {
      List<String> resultLines = new ArrayList<>();
      assertThat(failed.exists())
          .withFailMessage(format("File %s not exists", failed.getName()))
          .isTrue();
      grep(failed, format(expectedLine, s), resultLines);

      assertThat(resultLines.size())
          .withFailMessage(format("Matched lines:\n %s", join(",\n", resultLines)))
          .isEqualTo(expected);
    }
  }
}
