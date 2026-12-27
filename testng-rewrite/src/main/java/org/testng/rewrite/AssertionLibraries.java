package org.testng.rewrite;

import static java.nio.charset.StandardCharsets.ISO_8859_1;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.openrewrite.ExecutionContext;
import org.openrewrite.maven.MavenDownloadingException;
import org.openrewrite.maven.MavenExecutionContextView;
import org.openrewrite.maven.internal.MavenPomDownloader;
import org.openrewrite.maven.tree.MavenRepository;
import org.openrewrite.maven.tree.Pom;
import org.openrewrite.maven.tree.ResolvedDependency;
import org.openrewrite.maven.tree.ResolvedPom;
import org.openrewrite.maven.utilities.MavenArtifactDownloader;

/**
 * Finds the libraries whose classes call the TestNG assertions.
 *
 * <p>Such a library names TestNG in its POM, sometimes as an optional dependency or in the scope
 * {@code provided}. So this class downloads only the jars of these libraries, and not those of the
 * whole class path.
 */
final class AssertionLibraries {

  /** The types of {@code testng-asserts}, as a class file names them. */
  private static final Pattern ASSERTIONS =
      Pattern.compile(
          "org/testng/(Assert|AssertJUnit|FileAssert|asserts/|internal/(junit/|EclipseInterface))");

  private static final String RESULTS = AssertionLibraries.class.getName();

  private AssertionLibraries() {}

  static boolean contains(
      ResolvedDependency library, List<MavenRepository> repositories, ExecutionContext ctx) {
    if ("org.testng".equals(library.getGroupId())) {
      return false;
    }
    // The library knows the repository that it comes from, except in some Gradle builds.
    List<MavenRepository> sources =
        library.getRepository() == null ? repositories : List.of(library.getRepository());
    // The projects of a build share most of their libraries. The key has the repositories, because
    // a project can fail to download a library that another one finds.
    Map<String, Boolean> results =
        ctx.computeMessageIfAbsent(RESULTS, key -> new ConcurrentHashMap<>());
    String key =
        library.getGav()
            + " "
            + library.getClassifier()
            + sources.stream()
                .map(MavenRepository::getUri)
                .collect(Collectors.joining(" ", " ", ""));
    return results.computeIfAbsent(key, k -> callsAssertions(library, sources, ctx));
  }

  private static boolean callsAssertions(
      ResolvedDependency library, List<MavenRepository> sources, ExecutionContext ctx) {
    MavenPomDownloader poms = new MavenPomDownloader(ctx);
    try {
      Pom pom = poms.download(library.getGav().asGroupArtifactVersion(), null, null, sources);
      ResolvedPom resolved = pom.resolve(Collections.emptyList(), poms, sources, ctx);
      boolean usesTestNG =
          resolved.getRequestedDependencies().stream()
              .anyMatch(
                  dependency ->
                      !"test".equals(resolved.getValue(dependency.getScope()))
                          && "org.testng".equals(resolved.getValue(dependency.getGroupId()))
                          && "testng".equals(resolved.getValue(dependency.getArtifactId())));
      if (!usesTestNG) {
        return false;
      }
      MavenExecutionContextView maven = MavenExecutionContextView.view(ctx);
      Path jar =
          new MavenArtifactDownloader(
                  maven.getArtifactCache(), maven.getSettings(), error -> {}, ctx)
              .downloadArtifact(
                  library.getRepository() == null
                      ? library.withRepository(pom.getRepository())
                      : library);
      return jar != null && callsAssertions(jar);
    } catch (MavenDownloadingException | IOException e) {
      // For example a library of a private repository. The README tells what to do.
      return false;
    }
  }

  private static boolean callsAssertions(Path jar) throws IOException {
    try (JarFile file = new JarFile(jar.toFile())) {
      if (file.getEntry("org/testng/Assert.class") != null) {
        return false;
      }
      for (JarEntry entry : Collections.list(file.entries())) {
        if (entry.getName().endsWith(".class")) {
          try (InputStream content = file.getInputStream(entry)) {
            if (ASSERTIONS.matcher(new String(content.readAllBytes(), ISO_8859_1)).find()) {
              return true;
            }
          }
        }
      }
    }
    return false;
  }
}
