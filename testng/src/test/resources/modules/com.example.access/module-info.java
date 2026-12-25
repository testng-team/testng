module com.example.access {
  requires org.testng;

  exports com.example.access.exported;

  opens com.example.access.opened to
      org.testng;
}
