package org.testng.otr;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.testng.TestNG;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.testng.otr.samples.AnnotatedSample;
import org.testng.otr.samples.PassSample;

/** The listener works with each way that TestNG has to register one. */
public class RegistrationTest {

  private Path folder = Path.of("");

  @BeforeMethod
  public void createFolder() throws Exception {
    folder = Files.createTempDirectory("testng-otr");
    System.setProperty(OpenTestReportListener.FILE_PROPERTY, folder.resolve("a.xml").toString());
  }

  @AfterMethod(alwaysRun = true)
  public void clearProperty() {
    System.clearProperty(OpenTestReportListener.FILE_PROPERTY);
  }

  @Test
  public void annotation() throws Exception {
    TestNG testng = Report.newTestNG();
    testng.setTestClasses(new Class<?>[] {AnnotatedSample.class});
    testng.run();
    assertReported("passes");
  }

  @Test
  public void suiteFile() throws Exception {
    Path suite = folder.resolve("testng.xml");
    Files.writeString(
        suite,
        "<suite name='from a file'><listeners><listener class-name='"
            + OpenTestReportListener.class.getName()
            + "'/></listeners><test name='test'><classes><class name='"
            + PassSample.class.getName()
            + "'/></classes></test></suite>");
    TestNG testng = Report.newTestNG();
    testng.setTestSuites(List.of(suite.toString()));
    testng.run();
    assertReported("passes");
  }

  private void assertReported(String test) throws Exception {
    Report report = Report.read(folder.resolve("a.xml"), 0);
    assertThat(report.node(test).status()).isEqualTo("SUCCESSFUL");
  }
}
