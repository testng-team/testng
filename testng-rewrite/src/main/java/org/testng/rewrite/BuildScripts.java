package org.testng.rewrite;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.openrewrite.ExecutionContext;
import org.openrewrite.SourceFile;
import org.openrewrite.gradle.IsBuildGradle;
import org.openrewrite.gradle.marker.GradleProject;
import org.openrewrite.java.marker.JavaProject;

/**
 * Finds the main build script of each Gradle project.
 *
 * <p>OpenRewrite says that each script below the directory of a project is a script of this
 * project, also a script that the build applies, such as {@code gradle/publishing.gradle}, or no
 * longer uses. A dependency goes only to the main one.
 *
 * <p>The settings can give any name to the main script, and OpenRewrite does not keep this name.
 * But its Gradle plugin asks Gradle for the main script, and puts it before the other scripts of
 * the project. So the first script is the main one, whatever its name.
 */
final class BuildScripts {

  private final Map<@Nullable JavaProject, Path> scripts = new HashMap<>();

  void scan(SourceFile file, ExecutionContext ctx) {
    if (file.getMarkers().findFirst(GradleProject.class).isPresent()
        && Visitors.matches(new IsBuildGradle<>(), file, ctx)) {
      scripts.putIfAbsent(project(file), file.getSourcePath());
    }
  }

  boolean isMain(SourceFile file) {
    return file.getSourcePath().equals(scripts.get(project(file)));
  }

  private static @Nullable JavaProject project(SourceFile file) {
    return file.getMarkers().findFirst(JavaProject.class).orElse(null);
  }
}
