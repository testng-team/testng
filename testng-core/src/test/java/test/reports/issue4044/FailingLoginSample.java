package test.reports.issue4044;

import org.testng.annotations.Test;

/** Its test method fails, with a message that does not contain the password. */
public class FailingLoginSample extends LoginSample {

  @Override
  @Test(dataProvider = "accounts")
  public void login(String user, String password) {
    super.login(user, password);
    throw new IllegalStateException("the login failed");
  }
}
