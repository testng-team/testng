package x;

import org.testng.cli.jcommander.JCommanderCliRunner;

class Launcher {
  static int run(String[] args) {
    return new JCommanderCliRunner().run(args, null).getStatus();
  }

  public static void main(String[] args) {
    JCommanderCliRunner.main(args);
  }
}
