package test.reports.issue4044;

import static org.assertj.core.api.Assertions.assertThat;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/** Its test method and its configuration method both get the real password. */
public class LoginSample {

  static final String PASSWORD = "the-real-password";

  @DataProvider
  public Object[][] accounts() {
    return new Object[][] {{"a-visible-user", PASSWORD}};
  }

  @BeforeMethod
  public void prepare(Object[] row) {
    assertThat(row).containsExactly("a-visible-user", PASSWORD);
  }

  @Test(dataProvider = "accounts")
  public void login(String user, String password) {
    assertThat(password).isEqualTo(PASSWORD);
  }
}
