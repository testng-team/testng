package buildlogic

import groovy.util.Node
import groovy.util.NodeList
import groovy.xml.XmlParser
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.language.base.plugins.LifecycleBasePlugin
import org.gradle.work.DisableCachingByDefault

/**
 * Verifies that a published pom declares exactly the [expected] dependencies.
 *
 * A wiring mistake in the build silently changes what consumers resolve, so the set is pinned.
 * Versions are ignored on purpose: dependency bumps should not require touching the list.
 */
@DisableCachingByDefault(because = "Reading one small file is faster than the cache")
abstract class VerifyPublishedPomDependencies : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val pomFile: RegularFileProperty

    /** Each entry reads `group:artifact scope=<scope> optional=<true|false>`. */
    @get:Input
    abstract val expected: ListProperty<String>

    init {
        description = "Verifies the published pom declares exactly the expected dependencies"
        group = LifecycleBasePlugin.VERIFICATION_GROUP
    }

    @TaskAction
    fun verify() {
        val pom = XmlParser().parse(pomFile.get().asFile)
        // Only the project-level <dependencies>, not the ones under <dependencyManagement>
        val actual = pom.children("dependencies")
            .flatMap { it.children("dependency") }
            .map {
                "${it.childText("groupId")}:${it.childText("artifactId")}" +
                    " scope=${it.childText("scope") ?: "compile"}" +
                    " optional=${it.childText("optional") ?: "false"}"
            }
            .sorted()
        val wanted = expected.get().sorted()
        if (actual != wanted) {
            throw GradleException(
                "Published pom dependencies changed.\n" +
                    "Expected:\n  ${wanted.joinToString("\n  ")}\n" +
                    "Actual:\n  ${actual.joinToString("\n  ")}\n" +
                    "Update the expected list in the build file of ${project.name} if this is intended."
            )
        }
    }

    private fun Node.children(tag: String) = (get(tag) as NodeList).filterIsInstance<Node>()

    private fun Node.childText(tag: String) = children(tag).firstOrNull()?.text()?.trim()
}
