package com.example.guice;

import com.google.inject.AbstractModule;
import com.google.inject.Inject;
import com.google.inject.Module;
import org.testng.IModule;
import org.testng.TestNG;
import org.testng.annotations.Guice;
import org.testng.annotations.Test;

public class Main {

  public static void main(String[] args) {
    TestNG testng = new TestNG();
    testng.setOutputDirectory(System.getProperty("consumer.output"));
    testng.setTestClasses(new Class<?>[] {InjectedTest.class});
    testng.run();
    System.exit(testng.getStatus());
  }

  @Guice(modules = AnnotationModule.class)
  public static class InjectedTest {

    @Inject private String fromAnnotation;
    @Inject private StringBuilder fromService;

    @Test
    public void runs() {
      System.out.println("INJECTED " + fromAnnotation + " AND " + fromService);
    }
  }

  public static class AnnotationModule extends AbstractModule {

    @Override
    protected void configure() {
      bind(String.class).toInstance("annotation");
    }
  }

  public static class ServiceModule implements IModule {

    @Override
    public Module getModule() {
      return binder -> binder.bind(StringBuilder.class).toInstance(new StringBuilder("service"));
    }
  }
}
