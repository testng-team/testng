import buildlogic.VerifyPublishedPomDependencies

// An experiment for #3985. It is published to get feedback, but testng-bom does not list it, and no
// other module depends on it.
plugins {
    id("testng.published-java-library")
}

description = "Experimental Open Test Reporting listener for TestNG"

val openTestReportingVersion = "0.3.0"

dependencies {
    // The published jar, as a user has it. So this module sees only what that jar gives.
    api(projects.testng)
    implementation("org.opentest4j.reporting:open-test-reporting-events:$openTestReportingVersion")

    // The official validator, converter and HTML report. Only the tests use them.
    testImplementation("org.opentest4j.reporting:open-test-reporting-tooling-core:$openTestReportingVersion")
    testImplementation("org.apache.felix:org.apache.felix.framework:7.0.5")
    // ChildJvmTest reads the warning that the listener logs. Without a binding, slf4j drops it.
    testRuntimeOnly("org.slf4j:slf4j-simple:2.0.18")
}

tasks.jar {
    manifest {
        attributes(
            // A bundle of its own. testng-cli and testng-yaml are fragments because TestNG looks
            // for their classes. TestNG does not look for this listener: the user registers it.
            "Bundle-ManifestVersion" to 2,
            "Bundle-Name" to "TestNG Open Test Reporting",
            "Bundle-SymbolicName" to "org.testng.otr",
            "Bundle-Vendor" to rootProject.property("project.vendor.name").toString(),
            "Bundle-License" to "Apache-2.0",
            "Bundle-Description" to project.description.orEmpty(),
            // OSGi separates the qualifier of a pre-release with a dot, and refuses a hyphen.
            "Bundle-Version" to project.version.toString().removeSuffix("-SNAPSHOT").replaceFirst('-', '.'),
            "Import-Package" to """
                org.testng,
                org.testng.annotations,
                org.testng.log4testng,
                org.opentest4j.reporting.events.api;version="[0.3,0.4)",
                org.opentest4j.reporting.events.core;version="[0.3,0.4)",
                org.opentest4j.reporting.events.java;version="[0.3,0.4)",
                org.opentest4j.reporting.events.root;version="[0.3,0.4)",
                org.opentest4j.reporting.schema;version="[0.3,0.4)"
            """.trimIndent().replace("\n", ""),
            "Export-Package" to "org.testng.otr",
        )
    }
}

val verifyPublishedPomDependencies =
    tasks.register<VerifyPublishedPomDependencies>("verifyPublishedPomDependencies") {
        pomFile.set(layout.file(
            tasks.named<GenerateMavenPom>("generatePomFileForMavenPublication").map { it.destination }
        ))
        expected.set(
            listOf(
                "org.jspecify:jspecify scope=compile optional=false",
                "org.opentest4j.reporting:open-test-reporting-events scope=runtime optional=false",
                "org.testng:testng scope=compile optional=false",
            )
        )
    }

tasks.check {
    dependsOn(verifyPublishedPomDependencies)
}

tasks.test {
    // The tests run these classes themselves, and some of them fail on purpose.
    exclude("org/testng/otr/samples/**")

    // Some tests start this module from its jar, as a module and as a bundle.
    val jars = files(tasks.jar, configurations.runtimeClasspath)
    inputs.files(jars).withPropertyName("jars").withNormalizer(ClasspathNormalizer::class.java)
    jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-Dtestng.otr.jars=${jars.asPath}") })
}
