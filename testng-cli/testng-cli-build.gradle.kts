import buildlogic.VerifyPublishedPomDependencies
import buildlogic.osgiVersion

plugins {
    id("testng.published-java-library")
}

description = "Command line options of TestNG, for any command line parser"

dependencies {
    api(projects.testng)
}

tasks.jar {
    manifest {
        attributes(
            "Automatic-Module-Name" to "org.testng.cli",

            // A fragment of the TestNG bundle, not a bundle of its own. TestNG finds a command line
            // runner with ServiceLoader, through the class loader of its bundle. A runner such as
            // testng-cli-jcommander is a fragment too, so it shares that class loader and sees this
            // package without an import.
            "Bundle-ManifestVersion" to 2,
            "Bundle-Name" to "TestNG CLI",
            "Bundle-SymbolicName" to "org.testng.cli",
            "Bundle-Vendor" to rootProject.property("project.vendor.name").toString(),
            "Bundle-License" to "Apache-2.0",
            "Bundle-Description" to project.description.orEmpty(),
            "Bundle-Version" to osgiVersion(project.version.toString()),
            "Fragment-Host" to "org.testng;bundle-version=\"[8,9)\"",
            "Export-Package" to "org.testng.cli",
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
            )
        )
    }

tasks.check {
    dependsOn(verifyPublishedPomDependencies)
}
