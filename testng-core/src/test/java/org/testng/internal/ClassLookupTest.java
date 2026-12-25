package org.testng.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.testng.TestNGException;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class ClassLookupTest {

  @Test
  public void aClassLoaderThatThrowsNoClassDefFoundErrorIsSkipped() {
    ClassLookup.addClassLoader(
        new ClassLoader() {
          @Override
          public Class<?> loadClass(String name) {
            throw new NoClassDefFoundError();
          }
        });

    assertThat(ClassLookup.forName(UUID.randomUUID().toString())).isNull();
    assertThat(ClassLookup.forName(ClassLookupTest.class.getName()))
        .isEqualTo(ClassLookupTest.class);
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
