package test.reports.issue4044;

import org.testng.SkipException;
import org.testng.annotations.Test;

/** Its test method skips itself, with a message that does not contain the password. */
public class SkippedLoginSample extends LoginSample {

  @Override
  @Test(dataProvider = "accounts")
  public void login(String user, String password) {
    super.login(user, password);
    throw new SkipException("the login is not available");
  }
}
