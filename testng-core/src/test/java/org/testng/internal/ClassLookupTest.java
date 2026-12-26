package org.testng.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import org.testng.TestNGException;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class ClassLookupTest {

  private static final String NAME = ClassLookupTest.class.getName();

  @Test
  public void theContextClassLoaderComesBeforeTheAddedOnes() throws Exception {
    assertThat(forName(finds(String.class), finds(Integer.class))).isEqualTo(String.class);
  }

  @Test
  public void theAddedClassLoadersComeBeforeTheOneOfTestNG() throws Exception {
    assertThat(forName(findsNothing(), findsNothing(), finds(Integer.class)))
        .isEqualTo(Integer.class);
  }

  @Test
  public void theClassLoaderOfTestNGComesLast() throws Exception {
    assertThat(forName(findsNothing(), findsNothing())).isEqualTo(ClassLookupTest.class);
  }

  @Test
  public void aPropertyLeavesOutTheClassLoaderOfTestNG() throws Exception {
    String property = "skip.caller.clsLoader";
    String before = System.getProperty(property);
    System.setProperty(property, "true");
    try {
      assertThat(forName(findsNothing(), findsNothing())).isNull();
      assertThat(forName(findsNothing(), finds(Integer.class))).isEqualTo(Integer.class);
    } finally {
      if (before == null) {
        System.clearProperty(property);
      } else {
        System.setProperty(property, before);
      }
    }
  }

  /**
   * Looks up {@link #NAME} with a new copy of {@link ClassLookup}. The class loaders that a test
   * adds stay in a static list, so the copy keeps them out of the other tests.
   */
  private static Class<?> forName(ClassLoader context, ClassLoader... added) throws Exception {
    Class<?> lookup = new ClassLookupCopy().loadClass(ClassLookup.class.getName());
    assertThat(lookup).isNotEqualTo(ClassLookup.class);
    for (ClassLoader loader : added) {
      lookup.getMethod("addClassLoader", ClassLoader.class).invoke(null, loader);
    }
    Thread thread = Thread.currentThread();
    ClassLoader before = thread.getContextClassLoader();
    thread.setContextClassLoader(context);
    try {
      return (Class<?>) lookup.getMethod("forName", String.class).invoke(null, NAME);
    } finally {
      thread.setContextClassLoader(before);
    }
  }

  private static ClassLoader finds(Class<?> result) {
    return new ClassLoader(null) {
      @Override
      public Class<?> loadClass(String name) {
        return result;
      }
    };
  }

  private static ClassLoader findsNothing() {
    return new ClassLoader(null) {
      @Override
      public Class<?> loadClass(String name) throws ClassNotFoundException {
        throw new ClassNotFoundException(name);
      }
    };
  }

  /** Defines its own {@link ClassLookup}, and takes every other class from TestNG. */
  private static final class ClassLookupCopy extends ClassLoader {

    private ClassLookupCopy() {
      super(ClassLookup.class.getClassLoader());
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
      if (!name.equals(ClassLookup.class.getName())) {
        return super.loadClass(name, resolve);
      }
      synchronized (getClassLoadingLock(name)) {
        Class<?> loaded = findLoadedClass(name);
        if (loaded != null) {
          return loaded;
        }
        try (InputStream in = getResourceAsStream(name.replace('.', '/') + ".class")) {
          byte[] bytes = in.readAllBytes();
          return defineClass(name, bytes, 0, bytes.length);
        } catch (IOException e) {
          throw new ClassNotFoundException(name, e);
        }
      }
    }
  }

  @DataProvider
  public Object[][] namesOfThisClass() {
    String name = ClassLookupTest.class.getName();
    String classFile = ClassLookupTest.class.getResource("ClassLookupTest.class").getPath();
    String sourceFile = classFile.replace(".class", ".java");
    return new Object[][] {
      {name},
      {"class " + name},
      {classFile},
      {sourceFile},
      {classFile.replace('/', '\\')},
      // Another root than the path before.
      {"/other" + classFile},
    };
  }

  @Test(dataProvider = "namesOfThisClass")
  public void fileToClassAcceptsANameOrAFile(String file) {
    assertThat(ClassLookup.fileToClass(file)).isEqualTo(ClassLookupTest.class);
  }

  @DataProvider
  public Object[][] unknownClasses() {
    String directory = ClassLookupTest.class.getResource("ClassLookupTest.class").getPath();
    return new Object[][] {
      {"org.testng.Missing", "org.testng.Missing"},
      {"class org.testng.Missing", "org.testng.Missing"},
      {directory + "/Missing.class", directory + "/Missing.class"},
    };
  }

  @Test(dataProvider = "unknownClasses")
  public void fileToClassFailsForAnUnknownClass(String file, String reported) {
    assertThatThrownBy(() -> ClassLookup.fileToClass(file))
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining("Cannot load class from file: " + reported);
  }
}
