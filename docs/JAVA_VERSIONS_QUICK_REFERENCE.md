# Java Versions Quick Reference

The TestNG build uses a different Java version for each purpose. This page explains the roles. It gives
no version numbers, because they change over time.

## Where the numbers are

The `gradle.properties` file at the root of the repository holds the current values:

```bash
grep -E '^jdkBuildVersion|^targetJavaVersion' gradle.properties
```

This page and the other guides use these names for them:

| Name | Meaning | Where the value is |
|------|---------|--------------------|
| `<BUILD_VERSION>` | The JDK that compiles TestNG | `jdkBuildVersion` in `gradle.properties` |
| `<TARGET_VERSION>` | The oldest Java version that can run TestNG | `targetJavaVersion` in `gradle.properties` |
| `<TEST_VERSION>` | The JDK that runs the tests | You choose it. The default is `<TARGET_VERSION>` |

Replace each name in angle brackets before you run a command. A shell reads `<` as a redirection, so the
command fails with the name in it.

The CI tests more versions than the supported ones. `.github/workflows/matrix.mjs` lists them.

## The roles

### Build JDK

Gradle compiles the code with this JDK, through a [toolchain](BUILD_SYSTEM.md#gradle-toolchains). It is
the latest LTS release.

Use the same JDK to run Gradle:

```bash
# mise (recommended)
mise use java@temurin-<BUILD_VERSION>

# jenv
jenv local <BUILD_VERSION>

# or directly
export JAVA_HOME=/path/to/java-<BUILD_VERSION>
```

With SDKMAN, `sdk list java` shows the exact identifier to install.

### Target version

The compiler gets `--release=<TARGET_VERSION>`. So it accepts only the APIs of that version, and it
writes class files that this version can read. A newer build JDK does not change the published jar.

Each TestNG major supports the two latest LTS releases when it ships, and the older one is the target
version. The target version does not change within a major.

### Test JDK

Gradle starts a separate JVM for the tests. By default it is `<TARGET_VERSION>`, so that a local run finds
what breaks on the oldest supported Java. To choose another version, set `jdkTestVersion`:

```bash
./gradlew test -PjdkTestVersion=<TEST_VERSION>
```

If the JDK is not on your machine, Gradle downloads it, unless you set
`org.gradle.java.installations.auto-download` to `false`.

## Which version is used when

| Command | Gradle | Compiler | Class files | Tests |
|---------|--------|----------|-------------|-------|
| `./gradlew build` | your `JAVA_HOME` | `<BUILD_VERSION>` | `<TARGET_VERSION>` | `<TARGET_VERSION>` |
| `./gradlew build -PjdkTestVersion=<TEST_VERSION>` | your `JAVA_HOME` | `<BUILD_VERSION>` | `<TARGET_VERSION>` | `<TEST_VERSION>` |
| A CI test job | `<BUILD_VERSION>` | `<BUILD_VERSION>` | `<TARGET_VERSION>` | the version of the matrix row |

To see which Java runs Gradle, use `./gradlew --version`. To see all the parameters, use
`./gradlew parameters`.

## Do I need the build JDK to use TestNG?

No. You need it only to build TestNG itself. A project that uses TestNG needs `<TARGET_VERSION>` or later.
The [README](../README.md) gives the number.
