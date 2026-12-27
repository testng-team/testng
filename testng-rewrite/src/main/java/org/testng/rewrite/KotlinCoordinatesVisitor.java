package org.testng.rewrite;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.openrewrite.ExecutionContext;
import org.openrewrite.SourceFile;
import org.openrewrite.java.JavaIsoVisitor;
import org.openrewrite.java.tree.J;

/**
 * Changes the version in the coordinates of TestNG, such as {@code "org.testng:testng:7.13.0"}, in
 * the Gradle scripts in Kotlin.
 */
final class KotlinCoordinatesVisitor extends JavaIsoVisitor<ExecutionContext> {

  private static final Pattern COORDINATES = Pattern.compile("org\\.testng:testng:([\\w.-]+)");

  private final String version;

  KotlinCoordinatesVisitor(String version) {
    this.version = version;
  }

  @Override
  public boolean isAcceptable(SourceFile file, ExecutionContext ctx) {
    return file.getSourcePath().toString().endsWith(".gradle.kts") && super.isAcceptable(file, ctx);
  }

  @Override
  public J.Literal visitLiteral(J.Literal literal, ExecutionContext ctx) {
    Object value = literal.getValue();
    if (!(value instanceof String)) {
      return literal;
    }
    Matcher testng = COORDINATES.matcher((String) value);
    if (!testng.matches() || !UpgradeTestNG.isOlder(testng.group(1), version)) {
      return literal;
    }
    String coordinates = "org.testng:testng:" + version;
    return literal.withValue(coordinates).withValueSource('"' + coordinates + '"');
  }
}
