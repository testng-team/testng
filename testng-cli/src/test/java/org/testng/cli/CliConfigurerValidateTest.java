package org.testng.cli;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.Collections;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class CliConfigurerValidateTest {

  @Test
  public void nothingToRunIsRejected() {
    assertThatThrownBy(() -> CliConfigurer.validate(new CliOptions()))
        .isInstanceOf(CliParseException.class)
        .hasMessageContaining(
            "You need to specify at least one testng.xml, one class or one method");
  }

  @Test
  public void groupsWithoutTestClassIsRejected() {
    CliOptions cli = new CliOptions();
    cli.commandLineMethods = Collections.singletonList("com.acme.Sample.aMethod");
    cli.groups = "fast";

    assertThatThrownBy(() -> CliConfigurer.validate(cli))
        .isInstanceOf(CliParseException.class)
        .hasMessageContaining("Groups option should be used with testclass option");
  }

  @Test
  public void groupsWithTestClassIsAccepted() {
    CliOptions cli = new CliOptions();
    cli.testClass = "com.acme.Sample";
    cli.groups = "fast";

    assertThatCode(() -> CliConfigurer.validate(cli)).doesNotThrowAnyException();
  }

  /**
   * The parsed selection is what counts. Both of these used to reach the class loader and fail
   * there; since the option is split into a trimmed list they name nothing at all, and naming
   * nothing has to be rejected here rather than start a run with no classes.
   */
  @Test(dataProvider = "valuesThatNameNoClass")
  public void aTestClassOptionThatNamesNoClassIsRejected(String testClass) {
    CliOptions cli = new CliOptions();
    cli.testClass = testClass;

    assertThatThrownBy(() -> CliConfigurer.validate(cli))
        .isInstanceOf(CliParseException.class)
        .hasMessageContaining(
            "You need to specify at least one testng.xml, one class or one method");
  }

  @DataProvider(name = "valuesThatNameNoClass")
  public Object[][] valuesThatNameNoClass() {
    return new Object[][] {{""}, {" "}, {","}, {" , ,"}};
  }

  @Test
  public void suiteFilesAloneAreAccepted() {
    CliOptions cli = new CliOptions();
    cli.suiteFiles = Arrays.asList("testng.xml");

    assertThatCode(() -> CliConfigurer.validate(cli)).doesNotThrowAnyException();
  }

  @DataProvider
  public Object[][] commandLinesThatSelectSomething() {
    return new Object[][] {
      {"com.acme.Sample", null, null, null},
      {null, "tests.jar", null, null},
      {null, "tests.jar", "fast", null},
      {null, null, null, "com.acme.Sample.aMethod"},
    };
  }

  @Test(dataProvider = "commandLinesThatSelectSomething")
  public void aCommandLineThatSelectsSomethingIsAccepted(
      String testClass, String testJar, String groups, String method) {
    CliOptions cli = new CliOptions();
    cli.testClass = testClass;
    cli.testJar = testJar;
    cli.groups = groups;
    if (method != null) {
      cli.commandLineMethods = Collections.singletonList(method);
    }

    assertThatCode(() -> CliConfigurer.validate(cli)).doesNotThrowAnyException();
  }

  @Test
  public void excludedGroupsWithoutTestClassIsRejected() {
    CliOptions cli = new CliOptions();
    cli.commandLineMethods = Collections.singletonList("com.acme.Sample.aMethod");
    cli.excludedGroups = "slow";

    assertThatThrownBy(() -> CliConfigurer.validate(cli))
        .isInstanceOf(CliParseException.class)
        .hasMessageContaining("Groups option should be used with testclass option");
  }
}
