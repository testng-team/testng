package x;

import org.testng.TestNG;

class Launcher {
  static int run(String[] args) {
    return TestNG.privateMain(args, null).getStatus();
  }

  public static void main(String[] args) {
    TestNG.main(args);
  }
}
