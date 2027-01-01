package org.testng.rewrite;

import static org.openrewrite.gradle.Assertions.buildGradle;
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

  @DataProvider
  public Object[][] sharedVersions() {
    return new Object[][] {
      {"[libraries]\nother = { module = \"com.example:other\", version.ref = \"shared\" }\n"},
      {
        "[plugins]\nother = { id = \"com.example.other\", version.ref = \"shared\" }\n[libraries]\n"
      },
    };
  }

  @Test(dataProvider = "sharedVersions")
  public void theVersionOfSomethingElseStaysInTheCatalog(String others) {
    String catalog =
        "[versions]\nshared = \"7.13.0\"\n"
            + others
            + "a = { module = \"org.testng:testng\", %1$s }\n"
            + "b = { group = \"org.testng\", name = \"testng\", %1$s }\n";
    upgradeCatalog(
        String.format(catalog, "version.ref = \"shared\""),
        String.format(catalog, "version = \"8.0.0\""));
  }

  @DataProvider
  public Object[][] yamlCapabilities() {
    String yaml = "(\"org.testng:testng-yaml:8.0.0\")";
    return new Object[][] {
      {
        "testImplementation(\"org.testng:testng:7.13.0\") {\n        capabilities {\n            requireCapability(\"org.testng:testng-yaml\")\n        }\n    }",
        "testImplementation" + yaml
      },
      {
        "\"extraImplementation\"(libs.testng) { capabilities { requireCapabilities(\"org.testng:testng-yaml\") } }",
        "\"extraImplementation\"" + yaml
      },
      {
        "testImplementation(\"org.testng:testng:$v\") {\n        because(\"YAML\")\n        capabilities { requireFeature(\"yaml\") }\n    }",
        "testImplementation" + yaml + " {\n        because(\"YAML\")\n    }"
      },
      {
        "testImplementation(libs.testng) { capabilities { requireCapabilities(\"org.testng:testng-yaml\", \"org.testng:testng-guice\") } }",
        "/* TODO TestNG 8: the YAML capability is removed. Use the artifact org.testng:testng-yaml. */\n    testImplementation(libs.testng) { capabilities { requireCapabilities(\"org.testng:testng-yaml\", \"org.testng:testng-guice\") } }"
      },
      {
        "testImplementation(libs.testng) { capabilities { requireFeature(\"yaml\") } }",
        "testImplementation" + yaml
      },
      // The settings can give another name to the catalog.
      {
        "testImplementation(testLibs.testng.get()) { capabilities { requireFeature(\"yaml\") } }",
        "testImplementation" + yaml
      },
    };
  }

  @Test(dataProvider = "yamlCapabilities")
  public void theArtifactReplacesTheYamlCapability(String before, String after) {
    String kotlin = "dependencies {\n    %s\n}\n";
    String groovy = "dependencies {\n    %s\n}\n";
    rewriteRun(
        spec -> spec.recipe(toRecipe(() -> new YamlCapabilityVisitor("8.0.0", aliases()))),
        buildGradleKts(String.format(kotlin, before), String.format(kotlin, after)));
    if (!before.startsWith("\"")) {
      rewriteRun(
          spec -> spec.recipe(toRecipe(() -> new YamlCapabilityVisitor("8.0.0", aliases()))),
          buildGradle(String.format(groovy, before), String.format(groovy, after)));
    }
  }

  private static CatalogAliases aliases() {
    CatalogAliases aliases = new CatalogAliases();
    aliases.add("testng", true);
    aliases.add("tests", true);
    aliases.add("tests", false);
    aliases.add("my-library", false);
    return aliases;
  }

  @DataProvider
  public Object[][] otherLibraries() {
    return new Object[][] {
      {"\"com.example:my-library:1.0\""},
      {"\"com.example:my-library:$v\""},
      {"\"org.testng:testng-other:1.0\""},
      {"libs.my.library"},
      {"project(\":codec\")"},
      // A variable of the script, with the name of an alias.
      {"testng"},
      // Two catalogs have this alias, for different libraries.
      {"libs.tests"},
    };
  }

  @Test(dataProvider = "otherLibraries")
  public void theYamlFeatureOfAnotherLibraryStays(String library) {
    String script =
        "dependencies {\n    implementation("
            + library
            + ") { capabilities { requireFeature(\"yaml\") } }\n}\n";
    rewriteRun(
        spec -> spec.recipe(toRecipe(() -> new YamlCapabilityVisitor("8.0.0", aliases()))),
        buildGradleKts(script));
    rewriteRun(
        spec -> spec.recipe(toRecipe(() -> new YamlCapabilityVisitor("8.0.0", aliases()))),
        buildGradle(script));
  }

  @Test
  public void theCatalogTellsWhichAliasIsTestNG() {
    String script =
        "dependencies {\n    implementation(libs.%s) { capabilities { requireFeature(\"yaml\") } }\n}\n";
    rewriteRun(
        spec -> spec.recipe(new UpgradeTestNG("8.0.0")).expectedCyclesThatMakeChanges(1),
        toml(
            "[libraries]\nour-tests = \"org.testng:testng:7.13.0\"\nother = \"com.example:other:1.0\"\n",
            "[libraries]\nour-tests = \"org.testng:testng:8.0.0\"\nother = \"com.example:other:1.0\"\n",
            source -> source.path("gradle/libs.versions.toml")),
        buildGradleKts(
            String.format(script, "our.tests"),
            "dependencies {\n    implementation(\"org.testng:testng-yaml:8.0.0\")\n}\n",
            source -> source.path("a/build.gradle.kts")),
        buildGradleKts(
            String.format(script, "other"), source -> source.path("b/build.gradle.kts")));
  }

  @Test
  public void theOtherCapabilitiesStay() {
    rewriteRun(
        spec -> spec.recipe(toRecipe(() -> new YamlCapabilityVisitor("8.0.0", aliases()))),
        buildGradleKts(
            "dependencies {\n    testImplementation(libs.testng) { capabilities { requireCapability(\"org.testng:testng-guice\") } }\n}\n"));
  }

  @Test
  public void theTestngMigrationKeepsGradleJavaVersions() {
    String kotlin =
        "java {\n    toolchain.languageVersion = JavaLanguageVersion.of(17)\n}\n\n"
            + "dependencies {\n    testImplementation(\"org.testng:testng:7.13.0\")\n}\n";
    String kotlinAfter = kotlin.replace("7.13.0", "8.0.0");
    rewriteRun(
        spec -> spec.recipe(new UpgradeTestNG("8.0.0")).expectedCyclesThatMakeChanges(1),
        buildGradleKts(kotlin, kotlinAfter));

    String groovy =
        "java {\n    sourceCompatibility = JavaVersion.VERSION_11\n}\n\n"
            + "dependencies {\n    testImplementation 'org.testng:testng:7.13.0'\n}\n";
    String groovyAfter = groovy.replace("7.13.0", "8.0.0");
    rewriteRun(
        spec -> spec.recipe(new UpgradeTestNG("8.0.0")).expectedCyclesThatMakeChanges(1),
        buildGradle(groovy, groovyAfter));
  }

  @Test
  public void theJava21AndTestng8MigrationsUpgradeGradleAndAreIdempotent() {
    String kotlin =
        "java {\n    toolchain.languageVersion = JavaLanguageVersion.of(17)\n}\n\n"
            + "dependencies {\n    testImplementation(\"org.testng:testng:7.13.0\")\n}\n";
    String kotlinAfterJava21 = kotlin.replace("17", "21");
    String kotlinAfterBoth = kotlinAfterJava21.replace("7.13.0", "8.0.0");
    rewriteRun(
        spec ->
            spec.recipe(Recipes.external("org.openrewrite.java.migrate.UpgradeToJava21"))
                .expectedCyclesThatMakeChanges(1),
        buildGradleKts(kotlin, kotlinAfterJava21));
    rewriteRun(
        spec -> spec.recipe(new UpgradeTestNG("8.0.0")).expectedCyclesThatMakeChanges(1),
        buildGradleKts(kotlinAfterJava21, kotlinAfterBoth));
    rewriteRun(
        spec -> spec.recipe(Recipes.external("org.openrewrite.java.migrate.UpgradeToJava21")),
        buildGradleKts(kotlinAfterBoth));
    rewriteRun(spec -> spec.recipe(new UpgradeTestNG("8.0.0")), buildGradleKts(kotlinAfterBoth));

    String subprojectsKotlin =
        "subprojects {\n"
            + "    apply(plugin = \"java\")\n"
            + "    configure<JavaPluginExtension> {\n"
            + "        toolchain.languageVersion = JavaLanguageVersion.of(17)\n"
            + "    }\n"
            + "}\n";
    rewriteRun(
        spec ->
            spec.recipe(Recipes.external("org.openrewrite.java.migrate.UpgradeToJava21"))
                .expectedCyclesThatMakeChanges(1),
        buildGradleKts(subprojectsKotlin, subprojectsKotlin.replace("17", "21")));

    String groovy =
        "java {\n    sourceCompatibility = JavaVersion.VERSION_11\n}\n\n"
            + "dependencies {\n    testImplementation 'org.testng:testng:7.13.0'\n}\n";
    String groovyAfterJava21 = groovy.replace("VERSION_11", "VERSION_21");
    String groovyAfterBoth = groovyAfterJava21.replace("7.13.0", "8.0.0");
    rewriteRun(
        spec ->
            spec.recipe(Recipes.external("org.openrewrite.java.migrate.UpgradeToJava21"))
                .expectedCyclesThatMakeChanges(1),
        buildGradle(groovy, groovyAfterJava21));
    rewriteRun(
        spec -> spec.recipe(new UpgradeTestNG("8.0.0")).expectedCyclesThatMakeChanges(1),
        buildGradle(groovyAfterJava21, groovyAfterBoth));
    rewriteRun(
        spec -> spec.recipe(Recipes.external("org.openrewrite.java.migrate.UpgradeToJava21")),
        buildGradle(groovyAfterBoth));
    rewriteRun(spec -> spec.recipe(new UpgradeTestNG("8.0.0")), buildGradle(groovyAfterBoth));
  }

  private void upgradeCatalog(String before, @Nullable String after) {
    rewriteRun(
        spec -> spec.recipe(toRecipe(() -> new VersionCatalogVisitor("8.0.0"))),
        after == null
            ? toml(before, source -> source.path("gradle/libs.versions.toml"))
            : toml(before, after, source -> source.path("gradle/libs.versions.toml")));
  }
}
