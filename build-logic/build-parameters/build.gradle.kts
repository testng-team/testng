plugins {
    id("org.gradlex.build-parameters") version "1.4.5"
    id("com.github.vlsi.gradle-extensions") version "4.0.0"
    id("build-logic.kotlin-dsl-gradle-plugin")
}

buildParameters {
    // Other plugins can contribute parameters, so below list is not exhaustive
    enableValidation.set(false)
    pluginId("build-logic.build-params")
    bool("enableMavenLocal") {
        defaultValue.set(true)
        description.set("Add mavenLocal() to repositories")
    }
    integer("targetJavaVersion") {
        // Overridable via the root gradle.properties (single source of truth).
        defaultValue.set(21)
        mandatory.set(true)
        description.set("Java version for source and target compatibility")
    }
    integer("jdkBuildVersion") {
        // Overridable via the root gradle.properties (single source of truth).
        defaultValue.set(25)
        mandatory.set(true)
        description.set("JDK version to use for building JMeter. If the value is 0, then the current Java is used. (see https://docs.gradle.org/8.0/userguide/toolchains.html#sec:consuming)")
    }
    string("jdkBuildVendor") {
        description.set("JDK vendor to use building JMeter (see https://docs.gradle.org/8.0/userguide/toolchains.html#sec:vendors)")
    }
    string("jdkBuildImplementation") {
        description.set("Vendor-specific virtual machine implementation to use building JMeter (see https://docs.gradle.org/8.0/userguide/toolchains.html#selecting_toolchains_by_virtual_machine_implementation)")
    }
    integer("jdkTestVersion") {
        description.set("JDK version to use for testing TestNG. The default is targetJavaVersion. If the value is 0, then the build JDK is used. (see https://docs.gradle.org/8.0/userguide/toolchains.html#sec:consuming)")
    }
    string("jdkTestVendor") {
        description.set("JDK vendor to use testing JMeter (see https://docs.gradle.org/8.0/userguide/toolchains.html#sec:vendors)")
    }
    string("jdkTestImplementation") {
        description.set("Vendor-specific virtual machine implementation to use testing JMeter (see https://docs.gradle.org/8.0/userguide/toolchains.html#selecting_toolchains_by_virtual_machine_implementation)")
    }
    bool("sonarqube") {
        defaultValue.set(false)
        description.set("Report verification results to Sonarqube")
    }
    bool("skipAutostyle") {
        defaultValue.set(false)
        description.set("Skip AutoStyle verifications")
    }
    bool("failOnJavadocWarning") {
        defaultValue.set(true)
        description.set("Fail build on javadoc warnings")
    }
    bool("failOnRewriteDryRun") {
        defaultValue.set(false)
        description.set("Fail rewriteDryRun when OpenRewrite still has changes to make")
    }
    bool("failOnWritingStyle") {
        defaultValue.set(false)
        description.set("Fail the writing-style tasks when they report findings")
    }
    string("writingStyleSince") {
        description.set("Base git ref writingStyleCheckChanges compares against")
    }
    string("writingStyleBaseRefs") {
        description.set("Comma separated base refs to try when writingStyleSince is unset")
    }
    string("writingStyleValePath") {
        description.set("Exact Vale binary to run, instead of PATH or the npx fallback")
    }
    bool("skipErrorProne") {
        defaultValue.set(false)
        description.set("Skip Error Prone verifications")
    }
    bool("skipModernizer") {
        defaultValue.set(false)
        description.set("Skip the Modernizer audit of legacy API usages")
    }
    bool("failOnModernizer") {
        defaultValue.set(true)
        description.set("Fail the modernizer task when it reports violations")
    }
    bool("skipApiCompatibility") {
        defaultValue.set(false)
        description.set("Skip the japicmp API compatibility check of the published jar")
    }
    bool("failOnApiCompatibility") {
        defaultValue.set(true)
        description.set("Fail japicmp on binary or source incompatibilities with apiBaselineVersion (false: report only)")
    }
    string("apiBaselineVersion") {
        defaultValue.set("7.13.0")
        description.set("Released TestNG version the API compatibility checks compare against")
    }
    bool("release") {
        defaultValue.set(false)
        description.set("Create a release version (without -SNAPSHOT suffix)")
    }
    group("centralPortal") {
        enumeration("publishingType") {
            defaultValue.set("USER_MANAGED")
            values.addAll("AUTOMATIC", "USER_MANAGED")
            description.set("Publishing type for Central Portal: AUTOMATIC (auto-release) or USER_MANAGED (manual release from portal)")
        }
        string("expectedChecksums") {
            description.set("File with the output of scripts/bundle-checksums.sh that the bundle must match, or nothing is uploaded")
        }
        string("baseUrl") {
            description.set("Address of another portal, for the dry run of a release. Ends with a slash")
        }
    }
    group("signing") {
        group("pgp") {
            enumeration("enabled") {
                defaultValue.set("AUTO")
                values.addAll("AUTO", "OFF")
                description.set("Configures whether PGP signing should be enabled. AUTO enables signing for release versions, OFF disables signing")
            }
        }
    }
}
