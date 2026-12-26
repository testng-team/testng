module com.example.guice {
  requires com.google.guice;
  requires org.testng;

  // Open to every module: Guice generates classes in an unnamed module.
  opens com.example.guice;

  provides org.testng.IModule with
      com.example.guice.Main.ServiceModule;
}
