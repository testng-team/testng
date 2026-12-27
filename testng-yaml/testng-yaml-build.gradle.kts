import buildlogic.VerifyPublishedPomDependencies
import buildlogic.osgiVersion

plugins {
    id("testng.published-java-library")
}

description = "YAML suite file support for TestNG"

dependencies {
    api(projects.testng)
    // Also what the round trip tests use to load the emitted YAML with a plain parser, so that the
    // assertion does not depend on TestNG's own binding: testImplementation extends implementation.
    implementation("org.yaml:snakeyaml:2.6")

    // A binding, so that the deprecation warning the reader emits for an old key spelling is
    // observable at all: without one slf4j discards it and the assertion would pass on silence.
    testImplementation("org.slf4j:slf4j-simple:2.0.18")
}

tasks.jar {
    manifest {
        attributes(
            "Automatic-Module-Name" to "org.testng.yaml",

            // A fragment of the TestNG bundle, like testng-cli: ServiceLoader finds the parser in
            // the class loader of that bundle, without a service loader mediator.
            "Bundle-ManifestVersion" to 2,
            "Bundle-Name" to "TestNG YAML",
            "Bundle-SymbolicName" to "org.testng.yaml",
            "Bundle-Vendor" to rootProject.property("project.vendor.name").toString(),
            "Bundle-License" to "Apache-2.0",
            "Bundle-Description" to project.description.orEmpty(),
            "Bundle-Version" to osgiVersion(project.version.toString()),
            "Fragment-Host" to "org.testng;bundle-version=\"[8,9)\"",
            "Import-Package" to """
                org.yaml.snakeyaml;version="2.0",
                org.yaml.snakeyaml.constructor;version="2.0",
                org.yaml.snakeyaml.error;version="2.0",
                org.yaml.snakeyaml.introspector;version="2.0",
                org.yaml.snakeyaml.nodes;version="2.0"
            """.trimIndent().replace("\n", ""),
            "Export-Package" to "org.testng.yaml",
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
                "org.testng:testng scope=compile optional=false",
                "org.yaml:snakeyaml scope=runtime optional=false",
            )
        )
    }

tasks.check {
    dependsOn(verifyPublishedPomDependencies)
}

tasks.test {
    (testFramework.options as TestNGOptions).suites("src/test/resources/testng.xml")
}
