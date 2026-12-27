# TestNG Build System Documentation

This document explains how TestNG's Gradle build system works, including the use of Java toolchains, build parameters, and publishing configuration.

## Table of Contents

1. [Overview](#overview)
2. [Java Version Requirements](#java-version-requirements)
3. [Build Parameters](#build-parameters)
4. [Gradle Toolchains](#gradle-toolchains)
5. [Build Logic Plugins](#build-logic-plugins)
6. [Publishing to Maven Central](#publishing-to-maven-central)
7. [CI/CD Workflows](#cicd-workflows)
8. [Common Build Commands](#common-build-commands)

## Overview

TestNG uses a sophisticated Gradle build system with:
- **Composite builds** for build logic organization
- **Gradle toolchains** for multi-version Java support
- **Build parameters** for flexible configuration
- **Convention plugins** for consistent project setup

### Project Structure

```
testng/
├── build-logic/              # Composite build for build logic
│   ├── build-parameters/     # Defines build parameters
│   ├── basics/               # Basic utilities and toolchain config
│   ├── jvm/                  # Java/Kotlin compilation plugins
│   ├── code-quality/         # Testing and quality plugins
│   └── publishing/           # Maven publishing and signing
├── testng-core/              # Core TestNG implementation
├── testng-api/               # Public API
├── testng-reporters/         # HTML, XML and JUnit reporters
├── testng/                   # Main distribution (merged jar)
├── testng-cli/               # Command line options without a parser, published on its own
├── testng-otr/               # Open Test Reporting listener, an experiment, published on its own
├── testng-script/            # Script-based method selection, published on its own
├── testng-yaml/              # YAML suite files, published on its own
├── testng-rewrite/           # OpenRewrite recipes for the migration, published on its own
├── testng-bom/               # Maven BOM: the versions of the published artifacts, without testng-otr
└── [other modules]/
```

## Java Version Requirements

The build uses a different Java version for each purpose:

| Purpose | Java version | Configured by |
|---------|--------------|---------------|
| **Running Gradle** | `<BUILD_VERSION>` | Default JDK on your system |
| **Compiling code** | `<BUILD_VERSION>` | `jdkBuildVersion` in `gradle.properties` |
| **Target bytecode** | `<TARGET_VERSION>` | `targetJavaVersion` in `gradle.properties` |
| **Running tests** | `<TEST_VERSION>`, by default `<TARGET_VERSION>` | `-PjdkTestVersion=<TEST_VERSION>` |

[JAVA_VERSIONS_QUICK_REFERENCE.md](JAVA_VERSIONS_QUICK_REFERENCE.md) explains these roles and shows where
to read the current numbers. Replace each name in angle brackets before you run a command of this guide.

## Build Parameters

Build parameters are defined in `build-logic/build-parameters/build.gradle.kts` using the `org.gradlex.build-parameters` plugin.

### Key Build Parameters

```bash
# Java Versions
# gradle.properties sets jdkBuildVersion and targetJavaVersion, so do not pass them
-PjdkTestVersion=<TEST_VERSION>  # JDK version for running tests (default: targetJavaVersion)

# Publishing
-Prelease=true                # Create release version (no -SNAPSHOT)
-PcentralPortal.publishingType=AUTOMATIC  # Auto-release to Maven Central

# Signing
-Psigning.pgp.enabled=AUTO    # Enable PGP signing for releases

# Code Quality
-PskipAutostyle=true          # Skip code formatting checks
-PskipErrorProne=true         # Skip Error Prone checks
-PskipModernizer=true         # Skip the Modernizer audit
-PfailOnModernizer=false      # Only log the violations of the modernizer task (default: true)
-PskipApiCompatibility=true   # Skip the japicmp API compatibility check
-PfailOnApiCompatibility=false # Only report API incompatibilities (default: true, fail)
-PapiBaselineVersion=7.13.0   # Release the API is compared with (default: 7.13.0)
```

### Viewing All Parameters

```bash
./gradlew parameters
```

## Gradle Toolchains

Gradle toolchains allow using different Java versions for different tasks, even though Gradle itself runs with one Java version.

### How Toolchains Work

```
┌────────────────────────────────────────────────────────┐
│ Gradle Process (runs with the build JDK)               │
│                                                        │
│  ┌──────────────────────────────────────────┐          │
│  │ Task: compileJava                        │          │
│  │ Toolchain: jdkBuildVersion               │          │
│  │ Output: --release=targetJavaVersion      │          │
│  └──────────────────────────────────────────┘          │
│                                                        │
│  ┌──────────────────────────────────────────┐          │
│  │ Task: test                               │          │
│  │ Toolchain: jdkTestVersion                │          │
│  │ Spawns: a new JVM process                │          │
│  └──────────────────────────────────────────┘          │
│                                                        │
└────────────────────────────────────────────────────────┘
```

### Toolchain Configuration

The toolchain configuration is in `build-logic/jvm/src/main/kotlin/testng.java.gradle.kts`:

```kotlin
java {
    toolchain {
        configureToolchain(buildParameters.buildJdk)  // Uses jdkBuildVersion
    }
}

tasks.configureEach<JavaCompile> {
    options.release.set(buildParameters.targetJavaVersion)  // Targets the oldest supported version
}

tasks.configureEach<Test> {
    buildParameters.testJdk?.let {
        javaLauncher.convention(javaToolchains.launcherFor(it))  // Uses jdkTestVersion
    }
}
```

### What This Means

- **Gradle runs with:** The default Java on your system
- **Code compiles with:** The build JDK toolchain (via `jdkBuildVersion`)
- **Code targets:** The oldest supported version (via `targetJavaVersion` and `--release`)
- **Tests run with:** Configurable Java version (via `jdkTestVersion`)

## Build Logic Plugins

TestNG uses convention plugins organized in the `build-logic` composite build.

### Plugin Hierarchy

```
testng.java-library (most projects use this)
├── testng.java
│   ├── java-base
│   ├── testng.versioning
│   ├── testng.style
│   └── testng.repositories
└── testng.testing
    └── java-library

testng.published-java-library (for published modules)
├── testng.java-library
└── testng.maven-publish
    └── maven-publish

testng.writing-style (root project only)
└── build-logic.build-params
```

### Key Plugins

#### `testng.java.gradle.kts`
Configures Java compilation with toolchains:

- Sets build toolchain to `jdkBuildVersion`
- Configures `--release` flag for target compatibility
- Configures JavaExec tasks to use test toolchain

#### `testng.testing.gradle.kts`
Configures test execution:

- Applies TestNG test framework
- Sets test toolchain to `jdkTestVersion`
- Passes system properties to tests
- Configures test JVM arguments

#### `testng.maven-publish.gradle.kts`
Configures Maven publishing:

- Sets up Maven publications
- Configures POM metadata
- Configures snapshot repository for Central Snapshots

#### `testng.signing.gradle.kts`
Configures PGP signing:

- Signs artifacts for release builds
- Uses in-memory PGP keys from environment variables
- Only signs when `release=true` and `signing.pgp.enabled=AUTO`

## Publishing to Maven Central

TestNG uses the new **Maven Central Portal API** (replacing the legacy OSSRH system).

### Publishing Architecture

```
┌───────────────────────────────────────────────-──────────┐
│ Root Project (build.gradle.kts)                          │
│                                                          │
│  plugins {                                               │
│      id("com.gradleup.nmcp.aggregation") version "1.4.1" │
│  }                                                       │
│                                                          │
│  nmcpAggregation {                                       │
│      centralPortal {                                     │
│          username = CENTRAL_PORTAL_USERNAME              │
│          password = CENTRAL_PORTAL_PASSWORD              │
│          publishingType = AUTOMATIC or USER_MANAGED      │
│      }                                                   │
│      publishAllProjectsProbablyBreakingProjectIsolation()│
│  }                                                       │
└────────────────────────────────────────────────────────-─┘
                          │
                          │ Aggregates publications from:
                          ▼
┌─────────────────────────────────────────────────────────┐
│ Subprojects (testng, testng-core, testng-api, etc.)     │
│                                                         │
│  plugins {                                              │
│      id("testng.published-java-library")                │
│  }                                                      │
│                                                         │
│  publishing {                                           │
│      publications {                                     │
│          create<MavenPublication>("maven") { ... }      │
│      }                                                  │
│  }                                                      │
└─────────────────────────────────────────────────────────┘
```

### Publishing Tasks

```bash
# Publish release to Maven Central Portal
./gradlew publishAggregationToCentralPortal \
  -Prelease=true \
  -PcentralPortal.publishingType=AUTOMATIC

# Publish snapshot to Central Snapshots repository
./gradlew publishAllPublicationsToCentralSnapshotsRepository
```

### Environment Variables Required

```bash
# Maven Central Portal credentials
export CENTRAL_PORTAL_USERNAME="your-token-username"
export CENTRAL_PORTAL_PASSWORD="your-token-password"

# PGP signing (for releases)
export SIGNING_PGP_PRIVATE_KEY="-----BEGIN PGP PRIVATE KEY BLOCK-----..."
export SIGNING_PGP_PASSPHRASE="your-passphrase"
```

### Publishing Types

- **AUTOMATIC**: Artifacts are automatically published to Maven Central after validation
- **USER_MANAGED**: Artifacts are staged in the portal; you manually publish from https://central.sonatype.com/publishing

## CI/CD Workflows

TestNG uses GitHub Actions for continuous integration and publishing.

### Test Workflow (`.github/workflows/test.yml`)

The test workflow uses a matrix strategy to test across multiple Java versions, operating systems, and configurations.

#### Matrix Configuration

The matrix is generated by `.github/workflows/matrix.mjs`:

- **Java versions**: the supported LTS releases, the later releases, and early-access builds
- **Java distributions**: Corretto, Liberica, Microsoft, Oracle, Temurin, Zulu
- **Operating systems**: Ubuntu, Windows, macOS
- **Timezones**: America/New_York, Pacific/Chatham, UTC
- **Locales**: de_DE, fr_FR, ru_RU, tr_TR

#### How Multi-Version Testing Works

For each matrix job:

```yaml
- name: Set up Java ${{ matrix.non_ea_java_version }} (test) and <BUILD_VERSION> (Gradle + build)
  uses: actions/setup-java@v5
  with:
    java-version: |
      ${{ matrix.non_ea_java_version }}
      <BUILD_VERSION>  # Always install the build JDK
    distribution: ${{ matrix.java_distribution }}
```

**Key points:**

1. **Two Java versions are installed**: The matrix version and the build JDK
2. **The build JDK is listed last**, so it becomes the default
3. **Gradle runs with the build JDK**
4. **Tests run with the matrix version** (via `jdkTestVersion`)

```yaml
- name: Test
  uses: burrunan/gradle-cache-action@v2
  with:
    arguments: build
    properties: |
      jdkBuildVersion=<BUILD_VERSION>  # Compile with the build JDK
      jdkTestVersion=${{ matrix.java_version }}  # Test with matrix version
```

### Publish Workflow (`.github/workflows/publish-maven-central.yml`)

Manually triggered workflow for publishing releases:

```yaml
- name: Set up the JDK
  uses: actions/setup-java@v5
  with:
    distribution: 'temurin'
    java-version: ${{ env.RELEASE_JDK }}  # exact version

- name: Publish to Central Portal
  run: |
    ./gradlew publishAggregationToCentralPortal \
      -Prelease=true \
      -PcentralPortal.publishingType=${{ github.event.inputs.publishing_type }} \
      -PcentralPortal.expectedChecksums=<SHA256SUMS of a build on another machine>
```

See [Reproducible Builds](RELEASE_PROCESS.md#reproducible-builds) for the comparison and the dry run.

### Snapshot Workflow (`.github/workflows/publish-snapshot.yml`)

Automatically publishes snapshots on every push to master:

```yaml
- name: Publish Snapshot to Central
  run: |
    ./gradlew publishAllPublicationsToCentralSnapshotsRepository \
      -Prelease=false
```

## Common Build Commands

### Building

```bash
# Build everything
./gradlew build

# Build without tests. Note this also skips compiling them, so it is a smoke
# check, not a substitute for `./gradlew build`.
./gradlew build -x test

# Build with specific Java version for tests
./gradlew build -PjdkTestVersion=<TEST_VERSION>

# Clean build
./gradlew clean build
```

### Testing

```bash
# Run all tests
./gradlew test

# Run tests with another Java version
./gradlew test -PjdkTestVersion=<TEST_VERSION>

# Run specific test class
./gradlew :testng-core:test --tests "test.SimpleBaseTest"

# Run tests with extra JVM args
./gradlew test -Ptestng.test.extra.jvmargs="-Xmx2g -XX:+HeapDumpOnOutOfMemoryError"
```

### Publishing

```bash
# Publish to local Maven repository
./gradlew publishToMavenLocal

# Publish snapshot to Central Snapshots
./gradlew publishAllPublicationsToCentralSnapshotsRepository

# Publish release to Maven Central (automatic)
./gradlew publishAggregationToCentralPortal \
  -Prelease=true \
  -PcentralPortal.publishingType=AUTOMATIC

# Publish release to Maven Central (manual approval)
./gradlew publishAggregationToCentralPortal \
  -Prelease=true \
  -PcentralPortal.publishingType=USER_MANAGED
```

### Code Quality

```bash
# Run code formatting checks
./gradlew autostyleCheck

# Apply code formatting
./gradlew autostyleApply

# Skip code quality checks
./gradlew build -PskipAutostyle=true -PskipErrorProne=true

# List legacy API usages in production classes
./gradlew --no-parallel modernizer --rerun

# Compare the published API with the last release
./gradlew :testng:japicmp :testng:japicmpCli
```

The `modernizer` task runs [Gradle Modernizer](https://github.com/andygoossens/gradle-modernizer-plugin).
It reads the compiled production classes of each Java module. It reports calls to old APIs that
have a better replacement, such as `new Vector<>()`. It checks against `targetJavaVersion`, not the
build JDK. So it does not suggest an API that the target version does not have. The task leaves out
test classes and the test harness modules (`testng-test-kit`, `testng-test-osgi`). `check` depends
on the task, so CI runs it.

The task leaves out the rules against `Collections.emptyList()`, `emptyMap()`, `emptySet()` and
`singletonList(Object)`. `testng.modernizer.gradle.kts` in `build-logic/code-quality` lists them with
the reasons.

A violation fails the build. The task logs the source file, the line and the suggested replacement on
the console. `build/reports/modernizer/report.txt` holds only the count. Change the call. If the old
call must stay, exclude its exact signature in `testng.modernizer.gradle.kts`, with the reason.

Use `-PfailOnModernizer=false` to log the violations as warnings and continue the build. A run that
Gradle takes from the cache prints no warnings. `--rerun` makes Gradle run each `modernizer` task
again. Use `--no-parallel` to keep the warnings of different modules apart.

`:testng:japicmp` (part of `check`) compares the jar consumers get, the merged jar, with the
release named by `apiBaselineVersion`, using japicmp. It covers public and protected members of
every class of both jars, internal and non-exported packages included. The assertion classes
are in `org.testng:testng-asserts` and not in the merged jar (#3197), and the command line classes
are in `org.testng:testng-cli` (#2736). The ones that need JCommander are in
`org.testng:testng-cli-jcommander`, which has its own repository (#4066). The YAML classes are in
`org.testng:testng-yaml` (#2736). The accepted breaks list them all. Each side carries its own
dependencies, optional features included. Missing classes are not ignored, but japicmp only loads
a class from the classpath when a compared class needs it (a superclass or an interface), so a
missing dependency fails the task only then: dropping one that no compared class extends leaves it
green. The reports are in `testng/build/reports/japicmp`. Start with `summary.md`: it lists binary and
source incompatibilities in separate sections, with an `OSGi-exported` column that says whether the
row's package is in the `Export-Package` header of either jar. `index.html`, `report.md` and
`report.xml` are japicmp's own reports, unchanged. Either kind fails the task;
`-PfailOnApiCompatibility=false` only reports them.
In that mode, the task prints its warning only when it runs. A run that Gradle takes from the
cache prints nothing, but the reports still list the incompatibilities. Add `--rerun` to see the
warning again: `./gradlew :testng:japicmp -PfailOnApiCompatibility=false --rerun`.
`check` runs it, so every `build` job of the CI matrix does too; the `rewrite` job also runs
it on its own and uploads the reports as the `japicmp-report` artifact.

`:testng:japicmpCli` runs the same gate on the command line classes that moved to
`org.testng:testng-cli`. It compares the package `org.testng.cli` of that jar with the baseline
`testng.jar`. The reports are in `testng/build/reports/japicmp-cli`.

`:testng-rewrite:consumerTest` migrates whole Gradle and Maven projects with the published recipes, and
runs their tests with TestNG 8. `check` does not run it: it needs Java 11, 17 and 21, `mvn` and the
network. The `recipe_consumers` job of CI runs it. The projects are in
`testng-rewrite/src/test/resources/consumers`.

The property `testng-cli-jcommander.version` of `gradle.properties` is the version of
`org.testng:testng-cli-jcommander` that the recipes add to a project. It is empty until Maven Central has a
version: the recipes then add a comment instead of the dependency. `consumerTest` checks this comment, and
does not run the migrated test of the converter, which needs the dependency. The unit tests check both cases with an empty artifact that the build makes. To try a
published version, use
`./gradlew :testng-rewrite:consumerTest -Ptestng-cli-jcommander.version=<version>`. Then set the property.

`testng.api-compatibility.gradle.kts` lists the accepted breaks in `acceptedBreaks`. The list starts
empty for each new baseline. An entry names a class, a japicmp change type and the pull request:

- For a member, the entry also gives the `element`: its name and the types of its parameters.
- `CLASS_REMOVED` covers the whole class: its members, its supertypes and its removed nested classes.
- When the baseline does not deprecate the element, the entry must set `notDeprecatedReason`. Users
  got no warning, so the break needs a justification. Without it, the entry accepts nothing.
- A deprecated class is enough warning for its members and its nested classes, even without their own
  `@Deprecated`. The entry then needs no reason, and the report says `yes`. This is a TestNG policy.
- An entry that matches no break fails the task. A typo or a stale entry does not stay unnoticed.

For example:

```kotlin
AcceptedApiBreak("org.testng.Old", CLASS_REMOVED, "#1234"),
AcceptedApiBreak("org.testng.Api", METHOD_REMOVED, "#1234", ApiElement.method("run", "java.lang.String", "int")),
```

The `Deprecated in baseline` column of the report tells a planned removal from an accident. The
report lists the accepted breaks in a section of their own. A break in an `org.testng.internal*`
package exported through OSGi may be accepted when `CHANGELOG.md` records it under
*Possible backward incompatible changes*.

`compatibilityTest` compiles against the same `apiBaselineVersion`. In
`build-logic/code-quality/src/main/kotlin/buildlogic`, `ApiCompatibility.kt` holds the gate settings
and `AcceptedApiBreaks.kt` the rules. They use the
[rich report](https://github.com/melix/japicmp-gradle-plugin#custom-reports-and-failure-conditions)
of the japicmp plugin. `testng.api-compatibility.gradle.kts` holds the wiring.

### Viewing Configuration

```bash
# View all build parameters
./gradlew parameters

# View project dependencies
./gradlew :testng-core:dependencies

# View task dependencies
./gradlew :testng-core:test --dry-run
```

## Troubleshooting

### "Nmcp requires Java 17+"

**Problem:** You're running Gradle with Java 11 or earlier.

**Solution:** Use the build JDK to run Gradle:

```bash
# Check your Java version
java -version

# If using mise (recommended)
mise use java@temurin-<BUILD_VERSION>

# If using jenv
jenv local <BUILD_VERSION>
```

### "Could not find matching toolchain"

**Problem:** Gradle can't find the requested Java version.

**Solution:** Install the required Java version or let Gradle auto-download:

```bash
# Enable auto-download in gradle.properties
org.gradle.java.installations.auto-download=true

# Or install the version that the error message names, and let Gradle detect it
mise install java@temurin-<VERSION_IN_THE_ERROR>
```

### Tests fail with different Java version

**Problem:** Tests pass locally but fail in CI with a different Java version.

**Solution:** Test locally with the same Java version:

```bash
./gradlew test -PjdkTestVersion=<TEST_VERSION>
```

## Additional Resources

- [Gradle Toolchains Documentation](https://docs.gradle.org/current/userguide/toolchains.html)
- [Maven Central Portal Documentation](https://central.sonatype.org/publish/publish-portal-gradle/)
- [Nmcp Plugin Documentation](https://gradleup.github.io/nmcp/)
- [Build Parameters Plugin](https://github.com/gradlex-org/build-parameters)



