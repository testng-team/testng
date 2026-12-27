package org.testng.rewrite;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.openrewrite.Option;
import org.openrewrite.Recipe;

/**
 * Handles the classes that moved to {@code testng-cli-jcommander}.
 *
 * <p>This artifact has its own repository and its own versions. The property {@code
 * testng-cli-jcommander.version} of the build gives the version. While the property is empty, no
 * version is published, and this recipe adds a comment instead of the dependency.
 */
public final class AddCliJCommander extends Recipe {

  private static final String PACKAGE = "org.testng.cli.jcommander.";

  @Option(
      displayName = "Version",
      description =
          "The version of `testng-cli-jcommander`. Without a version, the recipe adds a comment to"
              + " the imports of its classes, and does not change the build files.",
      example = "1.0.0",
      required = false)
  private final @Nullable String version;

  public AddCliJCommander(@Nullable String version) {
    this.version = version;
  }

  public @Nullable String getVersion() {
    return version;
  }

  @Override
  public String getDisplayName() {
    return "Add `testng-cli-jcommander`";
  }

  @Override
  public String getDescription() {
    return "Adds `testng-cli-jcommander` to the projects that use its classes, after the other"
        + " recipes have changed the sources.";
  }

  @Override
  public List<Recipe> getRecipeList() {
    if (version == null || version.isBlank()) {
      return Stream.of("Converter", "JCommanderCliRunner", "JCommanderOptions")
          .map(
              type ->
                  new CommentRemovedType(
                      PACKAGE + type,
                      "TODO TestNG 8: add the dependency org.testng:testng-cli-jcommander, which"
                          + " has this class."))
          .collect(Collectors.toList());
    }
    return List.of(
        new AddMissingDependency(
            "org.testng", "testng-cli-jcommander", version, PACKAGE + ".*", true, null, null));
  }

  @Override
  public boolean equals(@Nullable Object o) {
    return o instanceof AddCliJCommander
        && String.valueOf(version).equals(String.valueOf(((AddCliJCommander) o).version));
  }

  @Override
  public int hashCode() {
    return String.valueOf(version).hashCode();
  }
}
