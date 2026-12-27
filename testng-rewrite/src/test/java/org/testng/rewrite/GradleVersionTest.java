package org.testng.rewrite;

import static org.openrewrite.gradle.Assertions.buildGradleKts;
import static org.openrewrite.test.RewriteTest.toRecipe;
import static org.openrewrite.toml.Assertions.toml;

import org.jspecify.annotations.Nullable;
import org.openrewrite.test.RewriteTest;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/** Checks the versions in the Gradle files that the recipes of OpenRewrite do not change. */
public class GradleVersionTest implements RewriteTest {

  @DataProvider
  public Object[][] catalogs() {
    return new Object[][] {
      {
        "[versions]\ntestng = \"%s\"\n[libraries]\nt = { module = \"org.testng:testng\", version.ref = \"testng\" }\n"
      },
      {"[libraries]\nt = { module = \"org.testng:testng\", version = \"%s\" }\n"},
      {"[libraries]\nt = { group = \"org.testng\", name = \"testng\", version = \"%s\" }\n"},
      {"[libraries]\nt = \"org.testng:testng:%s\"\n"},
    };
  }

  @Test(dataProvider = "catalogs")
  public void theCatalogGetsTheNewVersion(String catalog) {
    upgradeCatalog(String.format(catalog, "7.13.0"), String.format(catalog, "8.0.0"));
  }

  @Test(dataProvider = "catalogs")
  public void aLaterVersionStaysInTheCatalog(String catalog) {
    upgradeCatalog(String.format(catalog, "8.1.0"), null);
  }

  @DataProvider
  public Object[][] otherCatalogs() {
    return new Object[][] {
      {
        "[versions]\ntestng = \"7.13.0\"\n[libraries]\nt = { module = \"org.testng:other\", version.ref = \"testng\" }\n"
      },
      {"[libraries]\nt = { module = \"org.testng:testng\" }\n"},
      {
        "[libraries]\nt = { module = \"org.testng:testng\", version = { strictly = \"7.13.0\" } }\n"
      },
      {"[libraries]\nt = \"org.testng:testng-asserts:1.0.1\"\n"},
    };
  }

  @Test(dataProvider = "otherCatalogs")
  public void theOtherEntriesOfTheCatalogStay(String catalog) {
    upgradeCatalog(catalog, null);
  }

  @Test
  public void theKotlinScriptGetsTheNewVersionInAConfigurationWithQuotes() {
    String script =
        "dependencies {\n    \"integrationTestImplementation\"(\"org.testng:testng:%s\")\n}\n";
    rewriteRun(
        spec -> spec.recipe(toRecipe(() -> new KotlinCoordinatesVisitor("8.0.0"))),
        buildGradleKts(String.format(script, "7.13.0"), String.format(script, "8.0.0")));
  }

  @Test
  public void aLaterVersionStaysInTheKotlinScript() {
    rewriteRun(
        spec -> spec.recipe(toRecipe(() -> new KotlinCoordinatesVisitor("8.0.0"))),
        buildGradleKts(
            "dependencies {\n    \"testImplementation\"(\"org.testng:testng:8.1.0\")\n}\n"));
  }

  private void upgradeCatalog(String before, @Nullable String after) {
    rewriteRun(
        spec -> spec.recipe(toRecipe(() -> new VersionCatalogVisitor("8.0.0"))),
        after == null
            ? toml(before, source -> source.path("gradle/libs.versions.toml"))
            : toml(before, after, source -> source.path("gradle/libs.versions.toml")));
  }
}
