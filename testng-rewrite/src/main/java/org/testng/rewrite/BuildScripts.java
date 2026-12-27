package org.testng.rewrite;

import java.nio.file.Path;
import java.util.Comparator;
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
 */
final class BuildScripts {

  private final Map<@Nullable JavaProject, SourceFile> scripts = new HashMap<>();

  void scan(SourceFile file, ExecutionContext ctx) {
    if (file.getMarkers().findFirst(GradleProject.class).isPresent()
        && Visitors.matches(new IsBuildGradle<>(), file, ctx)) {
      scripts.merge(project(file), file, (a, b) -> ORDER.compare(a, b) <= 0 ? a : b);
    }
  }

  boolean isMain(SourceFile file) {
    SourceFile main = scripts.get(project(file));
    return main != null && main.getSourcePath().equals(file.getSourcePath());
  }

  /** The settings can give another name to the script, often one with the name of the project. */
  private static final Comparator<SourceFile> ORDER =
      Comparator.comparing((SourceFile file) -> file.getSourcePath().getNameCount())
          .thenComparing(file -> !name(file).startsWith("build.gradle"))
          .thenComparing(file -> !name(file).startsWith(projectName(file)))
          .thenComparing(BuildScripts::name);

  private static @Nullable JavaProject project(SourceFile file) {
    return file.getMarkers().findFirst(JavaProject.class).orElse(null);
  }

  private static String name(SourceFile file) {
    Path name = file.getSourcePath().getFileName();
    return name == null ? "" : name.toString();
  }

  private static String projectName(SourceFile file) {
    return file.getMarkers().findFirst(GradleProject.class).map(GradleProject::getName).orElse("");
  }
}
