module com.example.consumer {
  requires org.testng;

  opens com.example.consumer to
      org.testng;
}
