# TestNG migration recipes

These [OpenRewrite](https://docs.openrewrite.org) recipes change the sources and the build files of a
project from TestNG 7 to TestNG 8. They work with Maven and with Gradle.

The step that moves the assertions to AssertJ runs a recipe of OpenRewrite that does not have an open source
license. See [License](#license).

## Run the migration

Commit your work first, so that you can read the changes with `git diff`. Replace `<TESTNG_VERSION>`
with the version of TestNG that you want. The recipes have the same version as TestNG.

You can run the recipes on Java 11 or later. The result needs Java 21: see
[Move the build to Java 21](#move-the-build-to-java-21).

The commands name a version of the OpenRewrite plugin. Keep it: the later Gradle plugins need artifacts
that are not on Maven Central.

### Maven

```shell
mvn org.openrewrite.maven:rewrite-maven-plugin:6.46.1:run \
  -Drewrite.recipeArtifactCoordinates=org.testng:testng-rewrite:<TESTNG_VERSION> \
  -Drewrite.activeRecipes=org.testng.rewrite.MigrateToTestNG8
```

### Gradle

Add this to the `build.gradle.kts` file of the root project, and remove it after the migration:

```kotlin
plugins {
    id("org.openrewrite.rewrite") version "7.39.0"
}

repositories {
    mavenCentral()
}

dependencies {
    rewrite("org.testng:testng-rewrite:<TESTNG_VERSION>")
}

rewrite {
    activeRecipe("org.testng.rewrite.MigrateToTestNG8")
}
```

Then run the recipe. If Gradle runs out of memory, give it more with `-Dorg.gradle.jvmargs=-Xmx3g`.

```shell
./gradlew rewriteRun --no-parallel
```

### Check that the version has changed

When the build cannot download the POM of the new version of TestNG, for example because Maven Central
answers `429 Too Many Requests`, the recipe still changes the sources but keeps the old version of TestNG. The
build succeeds, with only the warning `Failed to download org.testng:testng`. Undo the changes with Git, then run
the recipe again.

The opposite can also occur. When Gradle cannot resolve the dependencies of the tests, the recipe can change the
version of TestNG but no source, and the build succeeds. If only the version changed, do the same.

## Move the build to Java 21

TestNG 8 needs Java 21 to compile and to run the tests. The recipes do not change the version of Java of
the project, because this also changes what you publish. Before you compile the result, check these settings:

| Build | Setting | Value |
|---|---|---|
| Gradle | `java.toolchain.languageVersion` | 21 or later |
| Gradle | `sourceCompatibility`, `targetCompatibility` and `options.release` of the code that uses TestNG | 21 or later |
| Gradle | `javaLauncher` of the `Test` tasks | 21 or later |
| Gradle | `jvmTarget` of the Kotlin code that uses TestNG | 21 or later |
| Gradle | The wrapper | 8.5 or later when Gradle itself runs on Java 21 |
| Maven | `JAVA_HOME`, or the JDK of `maven-toolchains-plugin` | 21 or later |
| Maven | `jdkToolchain` or `jvm` of Surefire and Failsafe | 21 or later |

With an older version, Gradle stops with `only compatible with JVM runtime version 21 or newer`, and Maven
stops with `class file has wrong version 65.0`.

The main code can stay on Java 11 or 17 when only the tests use TestNG. Keep running Maven or Gradle
on JDK 21 (or configure a Java 21 toolchain for the tests), and target Java 11 or 17 only for main code:

- **Maven:** Keep `<maven.compiler.release>11</maven.compiler.release>` (or `17`), and add
  `<maven.compiler.testRelease>21</maven.compiler.testRelease>` (`maven-compiler-plugin` 3.6.0 or later).
- **Gradle:** Use a Java 21 toolchain, set `options.release` to `11` or `17` on `compileJava`, and set
  `options.release = 21` on `compileTestJava`:

```kotlin
java {
    toolchain.languageVersion = JavaLanguageVersion.of(21)
}

tasks.compileJava {
    options.release = 11
}

tasks.compileTestJava {
    options.release = 21
}
```

Run the recipes on Java 21 too when you run them a second time.

### Migrate the whole project to Java 21 first

When you want to move both production code and tests to Java 21, run OpenRewrite's
[`UpgradeToJava21`](https://docs.openrewrite.org/recipes/java/migrate/upgradejava21) recipe first, then
run `MigrateToTestNG8`.

`UpgradeToJava21` belongs to `org.openrewrite.recipe:rewrite-migrate-java`, which uses the Moderne Source
Available License and pulls extra dependencies. `testng-rewrite` does not bundle it, so existing users do
not receive those dependencies or licenses by default. Running two steps also lets Gradle wrapper
(`8.5` or later) and Java 21 toolchain updates take effect before `MigrateToTestNG8` runs on Java 21.

Both artifacts come from Maven Central (`mavenCentral()`), and Gradle also needs the Gradle Plugin
Portal for `org.openrewrite.rewrite`.

#### Maven (two-step Java 21 and TestNG 8)

Run step 1 with a JDK that is compatible with your current build and at least as recent as the Java
version used by your sources (11 or later). A compiler toolchain alone does not change the JDK that
OpenRewrite uses to parse the sources:

```shell
mvn org.openrewrite.maven:rewrite-maven-plugin:6.46.1:run \
  -Drewrite.recipeArtifactCoordinates=org.openrewrite.recipe:rewrite-migrate-java:3.42.0 \
  -Drewrite.activeRecipes=org.openrewrite.java.migrate.UpgradeToJava21
```

Review the diff, switch `JAVA_HOME` to **Java 21** so Maven itself runs on Java 21 (switching only
the Maven toolchain is not enough), and update the Java version in your Maven toolchain if you use
one. Then run step 2:

```shell
mvn org.openrewrite.maven:rewrite-maven-plugin:6.46.1:run \
  -Drewrite.recipeArtifactCoordinates=org.testng:testng-rewrite:<TESTNG_VERSION> \
  -Drewrite.activeRecipes=org.testng.rewrite.MigrateToTestNG8
```

#### Gradle (two-step Java 21 and TestNG 8)

In the root `build.gradle.kts`, apply `id("org.openrewrite.rewrite") version "7.39.0"` and configure
step 1 first. Make sure the root project (or `dependencyResolutionManagement` in `settings.gradle.kts`)
declares `mavenCentral()`, because subproject-only repositories do not resolve the root `rewrite`
configuration. Run step 1 with a JDK that is compatible with your current build and at least as recent
as the Java version used by your sources (11 or later); a compiler toolchain alone does not change
the JDK that OpenRewrite uses to parse the sources:

```kotlin
dependencies {
    rewrite("org.openrewrite.recipe:rewrite-migrate-java:3.42.0")
}

rewrite {
    activeRecipe("org.openrewrite.java.migrate.UpgradeToJava21")
}
```

```shell
./gradlew rewriteRun --no-parallel
```

Review the diff, switch `JAVA_HOME` to **Java 21** so Gradle itself runs on Java 21, then update the
temporary block for step 2 and run it again:

```kotlin
dependencies {
    rewrite("org.testng:testng-rewrite:<TESTNG_VERSION>")
}

rewrite {
    activeRecipe("org.testng.rewrite.MigrateToTestNG8")
}
```

```shell
./gradlew rewriteRun --no-parallel
```

Remove the temporary `org.openrewrite.rewrite` plugin, the `rewrite(...)` dependency, and the `rewrite`
block, then build and test on Java 21.
Running either recipe a second time on the migrated project makes no further changes.

#### What `UpgradeToJava21` changes and limitations

- It raises `maven.compiler.release` (or `source`/`target`), Gradle `sourceCompatibility`,
  `targetCompatibility`, `jvmToolchain`, and `JavaLanguageVersion.of(...)` to `21`.
- It upgrades Gradle wrappers older than `8.5` (`UpdateGradleWrapper`), updates `maven-compiler-plugin`,
  and updates selected Java 8–21 APIs and dependencies (such as `guava`, `byte-buddy`, `modelmapper`, and
  `guice` via `UpgradeToJava17`). Check the diff before committing.
- It does not update Java versions in `gradle/libs.versions.toml`, custom Gradle convention plugins, or
  parent POMs outside the repository. Update those manually before running step 2 on Java 21.

## What the migration does

`org.testng.rewrite.MigrateToTestNG8` runs these steps:

- It moves the calls to `Assert` and `SoftAssert` to [AssertJ](https://assertj.github.io/doc/), and
  adds AssertJ to the build. When the build already has AssertJ, it upgrades it to the last version 3,
  because the migrated assertions do not compile with an old one. The TestNG assertion library is now deprecated.
- It adds `testng-asserts` only when the project still uses the other TestNG assertions, such as
  `AssertJUnit` and `FileAssert`, or when a library of the project calls the TestNG assertions, such as
  `org.reactivestreams:reactive-streams-tck`. The recipe downloads the libraries that depend on TestNG and
  reads their classes.
- It changes the version of TestNG, also in a Gradle version catalog. When something else in the catalog
  has the same version reference, TestNG gets a version of its own.
- It replaces the Gradle capability `org.testng:testng-yaml` with the artifact `testng-yaml`. It replaces the
  short form `requireFeature("yaml")` only on a dependency that it knows to be TestNG.
- It replaces the removed APIs that have an equivalent.
- It adds `testng-cli`, `testng-yaml` and `testng-script` to the projects that need them, for a suite file
  or for code that uses them.
- It changes the calls to the command line and to the converter of TestNG 7 to the classes of
  `testng-cli-jcommander`, which has its own versions. It adds this artifact when a version of it was
  published before these recipes. If not, a comment that starts with `TODO TestNG 8` asks you to add it.
- It adds JCommander to the projects that use it and got it only through TestNG 7.
- It adds a comment that starts with `TODO TestNG 8` to the uses of the removed public types and methods
  that you have to change yourself.

You can also run these recipes on their own:

| Recipe | Use |
|---|---|
| `org.testng.rewrite.MigrateAssertionsToAssertJ` | Only move the assertions, for example while you stay on TestNG 7 |
| `org.testng.rewrite.MigrateGuiceInjectToJakarta` | Move to Guice 7 and `jakarta.inject`. TestNG 8 does not require it, so the migration does not run it |

## What to check after the migration

Search for `TODO TestNG 8`, compile the project, and run the tests. The recipes do not handle these
cases:

- **Some assertions become stricter.** `TestNgToAssertj`, the OpenRewrite recipe that moves the
  assertions, changes `assertEquals` to `isEqualTo`. TestNG compares the elements of two iterators, or
  of a `List` and another type of collection. AssertJ calls `equals`, so the test fails. Use
  `containsExactlyElementsOf` for the collections, and `toIterable()` first for an iterator. The same
  applies to a class of your project that implements `Iterable`.
- **Two `NaN` values are no longer equal.** `Assert.assertEquals(aDouble, Double.NaN)` passes, but
  `assertThat(aDouble).isEqualTo(Double.NaN)` fails. Use `isNaN()`.
- **An assertion on a generic result does not compile.** For a method such as `<T> T get()`,
  `assertThat(get())` is ambiguous. Cast the result to the type that the test expects, such as
  `assertThat((Boolean) get()).isTrue()`, or to `Object` for `isEqualTo`, `isSameAs` and `isNull`.
- **An assertion on the literal `null` does not compile.** `Assert.assertNull(null)` becomes
  `assertThat(null)`, which is ambiguous.
- **A comparison of a `double` with a `float` does not compile.** `Assert.assertEquals(aDouble, 1.3f, 0.1f)`
  becomes `isCloseTo(1.3f, offset(0.1f))`, but AssertJ wants two `double` values. Write
  `isCloseTo(1.3, offset(0.1))`.
- **An assertion can stay on TestNG.** For example, `Assert.assertNull` stayed for a value whose type the
  project itself declares. The recipes then add `testng-asserts`, so the test still works. Change the call
  yourself, then remove `testng-asserts`.
- **Less readable code.** `TestNgToAssertj` also changes calls such as `List.of("a")` to `of("a")`, with a
  static import. For an assertion with a message, it uses `withFailMessage`, which hides the actual value.
  Use `as` to show the message and the values.
- **A dependency on JCommander that a source set does not need.** In Gradle, this can happen when your own
  build declares the types of JCommander, and a source set gets them through `sourceSets.main.output`. The
  recipes see only the dependencies on a project. Remove the dependency that they add.
- **AssertJ in another place.** The recipes upgrade AssertJ in the build files. They do not change its
  version in a Gradle version catalog, or in a parent POM or a BOM outside of the project.
- **Libraries that the recipes cannot read.** The recipes do not see a call to the TestNG assertions in a
  library that they cannot download, or that does not name TestNG in its POM. Then the tests fail with
  `NoClassDefFoundError: org/testng/Assert`. Add `org.testng:testng-asserts:1.0.1` yourself, with the scope
  `test` in Maven or the configuration `testRuntimeOnly` in Gradle.
- **Changes of behavior.** The comments show only the removed types and methods. Read
  [Possible backward incompatible changes](../CHANGELOG.md) for the rest, such as the DTD of a suite file,
  the argument files of the command line and the module path.
- **A Maven build with only some modules.** When `-pl` leaves out a parent POM of the project, the recipes
  change the sources but not the version of TestNG, and Maven reports a success. Run them on the whole
  build.
- **A capability in another form.** The recipes know the `capabilities` block of a dependency. They do not
  change it in a convention plugin, or in a dependency that a script builds in another way.
- **Scripts that start TestNG.** Change `java org.testng.TestNG` yourself. The recipes read only the
  sources, the build files and the suite files.

## License

The recipes of this module have the Apache 2.0 license, like the rest of TestNG. `TestNgToAssertj` (in
`rewrite-testing-frameworks`) and the optional `UpgradeToJava21` recipe (in `rewrite-migrate-java`) have
the [Moderne Source Available License](https://docs.moderne.io/licensing/moderne-source-available-license/).
OpenRewrite downloads `rewrite-testing-frameworks` when you run `MigrateToTestNG8`, and downloads
`rewrite-migrate-java` only when you opt in to the Java 21 step. The migrated project does not depend on
either artifact.
