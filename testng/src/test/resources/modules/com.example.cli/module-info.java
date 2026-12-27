module com.example.cli {
  requires org.testng;
  requires org.testng.cli;

  provides org.testng.ITestNGCliRunner with
      com.example.cli.Runner;
}
