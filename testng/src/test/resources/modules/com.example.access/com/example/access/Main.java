package com.example.access;

import java.lang.module.Configuration;
import java.lang.module.ModuleFinder;
import java.lang.reflect.AccessibleObject;
import java.nio.file.Path;
import java.util.Set;
import org.testng.ITestObjectFactory;
import org.testng.TestNG;

/** Prints what TestNG can do with each package, and what this module can do with TestNG. */
public class Main {

  private static final ITestObjectFactory FACTORY = new ITestObjectFactory() {};

  public static void main(String[] args) throws Exception {
    create("exported", com.example.access.exported.SampleTest.class);
    create("opened", com.example.access.opened.SampleTest.class);
    create("closed", com.example.access.closed.SampleTest.class);

    run("exported", com.example.access.exported.SampleTest.class);
    run("opened", com.example.access.opened.SampleTest.class);
    run("closed", com.example.access.closed.SampleTest.class);

    Class<?> layered = loadInANewLayer(Path.of(args[0]));
    create("layer", layered);
    run("layer", layered);

    openPrivateField(TestNG.class);
    openPrivateField(Class.forName("org.testng.internal.invokers.InvokedMethod"));
  }

  private static Class<?> loadInANewLayer(Path module) throws ClassNotFoundException {
    ModuleLayer boot = ModuleLayer.boot();
    Configuration configuration =
        boot.configuration()
            .resolve(ModuleFinder.of(module), ModuleFinder.of(), Set.of("com.example.consumer"));
    ModuleLayer layer =
        boot.defineModulesWithOneLoader(configuration, ClassLoader.getSystemClassLoader());
    return layer.findLoader("com.example.consumer").loadClass("com.example.consumer.ListenedTest");
  }

  private static void create(String name, Class<?> type) {
    String result;
    try {
      result = String.valueOf(FACTORY.newInstance(type).getClass() == type);
    } catch (RuntimeException e) {
      result = e.getCause().getClass().getSimpleName();
    }
    System.out.println("CREATE " + name + " " + result);
  }

  private static void run(String name, Class<?> type) {
    TestNG testng = new TestNG(false);
    testng.setOutputDirectory(System.getProperty("consumer.output"));
    testng.setTestClasses(new Class<?>[] {type});
    String result;
    try {
      testng.run();
      result = "status " + testng.getStatus();
    } catch (RuntimeException e) {
      result = String.valueOf(e);
    }
    System.out.println("RUN " + name + " " + result);
  }

  private static void openPrivateField(Class<?> type) {
    String result;
    try {
      AccessibleObject.setAccessible(type.getDeclaredFields(), true);
      result = "open";
    } catch (RuntimeException e) {
      result = e.getClass().getSimpleName();
    }
    System.out.println("DEEP REFLECTION ON " + type.getName() + " " + result);
  }
}
