package org.testng.reporters.jq;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.testng.IReporter;
import org.testng.ISuite;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.reporters.XMLStringBuffer;
import org.testng.xml.XmlSuite;
import test.SimpleBaseTest;

/**
 * The groups the jq report lists for a suite. A group name is only meaningful inside its suite: two
 * suites may each have a group {@code g} holding different methods, and the panel of one suite must
 * not list the methods of the other.
 */
public class ModelGroupsTest extends SimpleBaseTest {

  @Test(description = "GITHUB-3866: a group panel lists only the methods of its own suite")
  public void methodsInGroupAreScopedToTheirSuite() {
    GroupReader reader = new GroupReader();
    TestNG testng =
        create(
            List.of(
                createXmlSuite("SuiteA", "TestA", OnlyInSuiteA.class),
                createXmlSuite("SuiteB", "TestB", OnlyInSuiteB.class)));
    testng.addListener(reader);
    testng.run();

    // TestNG catches whatever a reporter throws and prints it to stderr, so a reader that blew
    // up would otherwise look exactly like a run that listed nothing.
    assertThat(reader.failure).isNull();
    assertThat(reader.methodsBySuiteName)
        .containsEntry("SuiteA", List.of("onlyInSuiteA"))
        .containsEntry("SuiteB", List.of("onlyInSuiteB"));
    // The group name alone still answers the union over every suite, as it always did.
    assertThat(reader.methodsInGroupAcrossSuites).containsExactly("onlyInSuiteA", "onlyInSuiteB");
    // The panel itself, not only the model it reads: a panel that asked the model for the
    // group name alone would list both methods under each suite.
    assertThat(reader.panelBySuiteName.get("SuiteA"))
        .contains("onlyInSuiteA")
        .doesNotContain("onlyInSuiteB");
    assertThat(reader.panelBySuiteName.get("SuiteB"))
        .contains("onlyInSuiteB")
        .doesNotContain("onlyInSuiteA");
  }

  public static class OnlyInSuiteA {

    @Test(groups = "g")
    public void onlyInSuiteA() {}
  }

  public static class OnlyInSuiteB {

    @Test(groups = "g")
    public void onlyInSuiteB() {}
  }

  /** Reads the model and renders {@link GroupPanel}, once every suite has finished. */
  private static final class GroupReader implements IReporter {

    final Map<String, List<String>> methodsBySuiteName = new HashMap<>();

    final Map<String, String> panelBySuiteName = new HashMap<>();

    List<String> methodsInGroupAcrossSuites = List.of();

    /** Whatever went wrong in here, which TestNG would otherwise print to stderr and drop. */
    @Nullable Exception failure;

    @Override
    public void generateReport(
        List<XmlSuite> xmlSuites, List<ISuite> suites, String outputDirectory) {
      try {
        Model model = new Model(suites);
        GroupPanel panel = new GroupPanel(model);
        for (ISuite suite : suites) {
          methodsBySuiteName.put(suite.getName(), model.getMethodsInGroup(suite, "g"));
          XMLStringBuffer xsb = new XMLStringBuffer("");
          panel.writeContent(suite, xsb);
          panelBySuiteName.put(suite.getName(), xsb.toXML());
        }
        methodsInGroupAcrossSuites = model.getMethodsInGroup("g");
      } catch (Exception reading) {
        failure = reading;
      }
    }
  }
}
