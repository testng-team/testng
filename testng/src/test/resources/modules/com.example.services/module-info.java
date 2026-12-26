module com.example.services {
  requires org.testng;

  provides org.testng.ITestNGCliRunner with
      com.example.services.CliRunner;
  provides org.testng.ITestNGListener with
      com.example.services.Listener;
  provides org.testng.xml.ISuiteParser with
      com.example.services.SuiteParser;
}
