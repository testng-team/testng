package org.testng.rewrite;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.openrewrite.Recipe;
import org.openrewrite.config.Environment;
import org.openrewrite.java.JavaParser;

/** What the tests share: the recipes by name, the TestNG 7 class path and the sample files. */
final class Recipes {

  private Recipes() {}

  static Recipe recipe(String simpleName) {
    return Environment.builder()
        .scanRuntimeClasspath("org.testng", "org.openrewrite.java.testing.testng")
        .build()
        .activateRecipes("org.testng.rewrite." + simpleName);
  }

  static Recipe external(String name) {
    return Environment.builder().scanRuntimeClasspath().build().activateRecipes(name);
  }

  static JavaParser.Builder<?, ?> testng7() {
    List<Path> classpath =
        Arrays.stream(System.getProperty("testng.rewrite.testng7").split(File.pathSeparator))
            .map(Path::of)
            .toList();
    return JavaParser.fromJavaVersion().classpath(classpath);
  }

  static String sample(String name) {
    try (InputStream sample = Recipes.class.getResourceAsStream("/" + name)) {
      if (sample == null) {
        throw new IllegalArgumentException("No sample " + name);
      }
      return new String(sample.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new IllegalStateException("Cannot read the sample " + name, e);
    }
  }
}
