package org.testng.rewrite;

import org.openrewrite.SourceFile;
import org.openrewrite.java.marker.JavaSourceSet;

/** The names of the source sets, and those of their Gradle configurations. */
final class SourceSets {

  static final String MAIN = "main";
  static final String TEST = "test";

  private SourceSets() {}

  /** The source set of a file. A file outside of a source set is for the tests. */
  static String of(SourceFile file) {
    return file.getMarkers()
        .findFirst(JavaSourceSet.class)
        .map(JavaSourceSet::getName)
        .orElse(TEST);
  }

  static String configuration(String sourceSet, String name) {
    return MAIN.equals(sourceSet)
        ? name
        : sourceSet + Character.toUpperCase(name.charAt(0)) + name.substring(1);
  }
}
