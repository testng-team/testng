package test.ignore.issue3726;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;
import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.testhelper.CompiledCode;
import org.testng.testhelper.SimpleCompiler;
import org.testng.testhelper.SourceCode;
import org.testng.testhelper.TestNGSimpleClassLoader;
import test.SimpleBaseTest;
import test.ignore.issue3726.free.mid.deep.FreeSample;
import test.ignore.issue3726.lonely.sub.OrphanSample;
import test.ignore.issue3726.pkg.LoadedSample;
import test.ignore.issue3726.pkg.mid.deep.DeepSample;
import test.ignore.issue3726.pkg.mid2.NearSample;

/**
 * GITHUB-3726. An {@code @Ignore} on a package reaches the tests of every sub-package: the search
 * through the parent packages reads each parent package's {@code package-info} on demand, so a
 * parent package in which Java has loaded no class does not end the search. Each package is read in
 * the context of the class loader of the test class, so a test class that an isolated class loader
 * defined does not read the same-named package of the loader of TestNG. A sub-package tree that
 * carries no {@code @Ignore} anywhere still runs.
 */
public class IssueTest extends SimpleBaseTest {

  private static final String SPLIT_PACKAGE = "test.ignore.issue3726.split";

  /**
   * The ignored package holds a loaded class, so the search finds the package annotation once it
   * steps over the class-free {@code pkg.mid} package between {@code DeepSample} and the ignored
   * package. {@code NearSample} takes the direct route through a loaded parent and is ignored
   * before and after the fix. An ignored method is disabled and reported neither as passed nor as
   * skipped, so the run must report nothing at all.
   */
  @Test(description = "GITHUB-3726")
  public void packageIgnoreReachesSubpackageWhenAMiddlePackageHoldsNoClass() {
    Run run = new Run(LoadedSample.class, DeepSample.class, NearSample.class);
    assertThat(run.passed()).isEmpty();
    assertThat(run.skipped()).isEmpty();
  }

  /**
   * The ignored package holds no class at all, only its {@code package-info}, so even the parent
   * package of {@code OrphanSample} has no loaded {@code Package} object and the search must load
   * the {@code package-info} to find the annotation.
   */
  @Test(description = "GITHUB-3726")
  public void packageIgnoreReachesSubpackageWhenTheIgnoredPackageHoldsNoClass() {
    Run run = new Run(OrphanSample.class);
    assertThat(run.passed()).isEmpty();
    assertThat(run.skipped()).isEmpty();
  }

  /** A sub-package tree without any {@code @Ignore} keeps running through class-free packages. */
  @Test(description = "GITHUB-3726")
  public void subpackageTreeWithoutAnyIgnoreStillRuns() {
    Run run = new Run(FreeSample.class);
    assertThat(run.passed()).containsExactly("FreeSample.freeTest");
    assertThat(run.skipped()).isEmpty();
  }

  /**
   * An isolated class loader defines the test class and the {@code package-info} of its package,
   * while the class loader of these tests defines {@link test.ignore.issue3726.split.Marker} in the
   * same-named package without an annotated {@code package-info}. The {@code @Ignore} must be read
   * in the context of the class loader of the test class: a lookup in the context of the loader of
   * TestNG finds the unannotated same-named package of the other loader, misses the annotation and
   * leaves the test enabled.
   */
  @Test(description = "GITHUB-3726")
  public void packageIgnoreIsReadInTheLoaderOfTheTestClass()
      throws IOException, ClassNotFoundException {
    Class.forName(SPLIT_PACKAGE + ".Marker");
    TestNGSimpleClassLoader loader = new TestNGSimpleClassLoader();
    String sampleSource =
        "package "
            + SPLIT_PACKAGE
            + ";\n"
            + "public class IsolatedSample {\n"
            + "  @org.testng.annotations.Test\n"
            + "  public void isolatedTest() {}\n"
            + "}\n";
    String packageInfoSource =
        "@org.testng.annotations.Ignore\n" + "package " + SPLIT_PACKAGE + ";\n";
    File output = SimpleCompiler.createTempDir();
    List<CompiledCode> compiled =
        SimpleCompiler.compileSourceCode(
            new SourceCode(SPLIT_PACKAGE, "IsolatedSample", sampleSource, output, false),
            new SourceCode(SPLIT_PACKAGE, "package-info", packageInfoSource, output, false));
    // The package-info comes first, so the package carries its annotation when it is read.
    loader.injectByteCode(compiled.get(1));
    Run run = new Run(loader.injectByteCode(compiled.get(0)));
    assertThat(run.passed()).isEmpty();
    assertThat(run.skipped()).isEmpty();
  }

  /**
   * The test class sits in a child package of the ignored package, and the parent package holds no
   * loaded class of the isolated loader, so the search must step from the child package to the
   * parent and read its annotated {@code package-info} there. The lookup of the parent package must
   * answer in the context of the class loader of the test class: the loader of these tests holds
   * {@link test.ignore.issue3726.split.Marker} in the same-named parent package without an
   * annotated {@code package-info}, so a caller-loader lookup reads the unannotated package and
   * leaves the test enabled.
   */
  @Test(description = "GITHUB-3726")
  public void parentPackageIgnoreIsReadInTheLoaderOfTheTestClass()
      throws IOException, ClassNotFoundException {
    Class.forName(SPLIT_PACKAGE + ".Marker");
    TestNGSimpleClassLoader loader = new TestNGSimpleClassLoader();
    String childPackage = SPLIT_PACKAGE + ".child";
    String sampleSource =
        "package "
            + childPackage
            + ";\n"
            + "public class IsolatedChildSample {\n"
            + "  @org.testng.annotations.Test\n"
            + "  public void isolatedChildTest() {}\n"
            + "}\n";
    String packageInfoSource =
        "@org.testng.annotations.Ignore\n" + "package " + SPLIT_PACKAGE + ";\n";
    File output = SimpleCompiler.createTempDir();
    List<CompiledCode> compiled =
        SimpleCompiler.compileSourceCode(
            new SourceCode(childPackage, "IsolatedChildSample", sampleSource, output, false),
            new SourceCode(SPLIT_PACKAGE, "package-info", packageInfoSource, output, false));
    // The package-info of the parent package comes first, so the parent carries its annotation
    // when the search steps up to it.
    loader.injectByteCode(compiled.get(1));
    Run run = new Run(loader.injectByteCode(compiled.get(0)));
    assertThat(run.passed()).isEmpty();
    assertThat(run.skipped()).isEmpty();
  }

  /** Runs the given classes and keeps the names of the passed and skipped test methods. */
  private static final class Run {

    private final TestListenerAdapter results = new TestListenerAdapter();

    private Run(Class<?>... classes) {
      TestNG testng = create(classes);
      testng.addListener(results);
      testng.run();
    }

    private List<String> passed() {
      return names(results.getPassedTests());
    }

    private List<String> skipped() {
      return names(results.getSkippedTests());
    }

    private static List<String> names(Collection<ITestResult> results) {
      return results.stream()
          .map(
              result ->
                  result.getMethod().getTestClass().getRealClass().getSimpleName()
                      + "."
                      + result.getMethod().getMethodName())
          .collect(Collectors.toList());
    }
  }
}
