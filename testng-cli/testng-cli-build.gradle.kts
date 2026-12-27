import buildlogic.VerifyPublishedPomDependencies
import buildlogic.osgiVersion

plugins {
    id("testng.published-java-library")
}

description = "Command line front end for TestNG"

dependencies {
    api(projects.testng)
    api("org.jcommander:jcommander:3.0")
    // Only Converter needs it, so a consumer that converts YAML suites adds it.
    compileOnly(projects.testngYaml)
    testRuntimeOnly(projects.testngYaml)
}

tasks.jar {
    manifest {
        attributes(
            "Automatic-Module-Name" to "org.testng.cli",

            // A fragment of the TestNG bundle, not a bundle of its own. TestNG finds the runner with
            // ServiceLoader, through the class loader of its bundle. A fragment shares that class
            // loader, so TestNG finds the runner without a service loader mediator.
            "Bundle-ManifestVersion" to 2,
            "Bundle-Name" to "TestNG CLI",
            "Bundle-SymbolicName" to "org.testng.cli",
            "Bundle-Vendor" to rootProject.property("project.vendor.name").toString(),
            "Bundle-License" to "Apache-2.0",
            "Bundle-Description" to project.description.orEmpty(),
            "Bundle-Version" to osgiVersion(project.version.toString()),
            "Fragment-Host" to "org.testng;bundle-version=\"[8,9)\"",
            "Import-Package" to "com.beust.jcommander;version=\"3.0\"",
            "Export-Package" to "org.testng.cli,org.testng.cli.jcommander",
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
                "org.jcommander:jcommander scope=compile optional=false",
                "org.jspecify:jspecify scope=compile optional=false",
                "org.testng:testng scope=compile optional=false",
            )
        )
    }

tasks.check {
    dependsOn(verifyPublishedPomDependencies)
}
