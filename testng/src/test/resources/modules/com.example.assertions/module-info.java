module com.example.assertions {
  requires org.testng;
  requires org.testng.asserts;

  opens com.example.assertions to
      org.testng;
}
