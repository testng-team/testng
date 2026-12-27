import buildlogic.VerifyPublishedPomDependencies
import buildlogic.osgiVersion

plugins {
    id("testng.published-java-library")
}

description = "Script-based method selection for TestNG"

dependencies {
    api(projects.testng)
    // The user picks the script engine, so the published pom names none.
    testImplementation("org.apache-extras.beanshell:bsh:2.0b6")
    testRuntimeOnly("org.apache.groovy:groovy-jsr223:5.0.7")
}

tasks.test {
    // The tests run these classes themselves, and one of them fails on purpose.
    exclude("org/testng/script/samples/**")
}

tasks.jar {
    manifest {
        attributes(
            "Automatic-Module-Name" to "org.testng.script",

            // A fragment of the TestNG bundle, as testng-cli is. TestNG loads the implementation by
            // its name, through the class loader of its bundle. A fragment shares that class loader.
            "Bundle-ManifestVersion" to 2,
            "Bundle-Name" to "TestNG Script",
            "Bundle-SymbolicName" to "org.testng.script",
            "Bundle-Vendor" to rootProject.property("project.vendor.name").toString(),
            "Bundle-License" to "Apache-2.0",
            "Bundle-Description" to project.description.orEmpty(),
            "Bundle-Version" to osgiVersion(project.version.toString()),
            "Fragment-Host" to "org.testng;bundle-version=\"[8,9)\"",
            "Import-Package" to "javax.script",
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
