package buildlogic

import java.io.File
import java.util.jar.JarFile
import me.champeau.gradle.japicmp.JapicmpTask
import me.champeau.gradle.japicmp.report.PostProcessRuleConfiguration
import org.gradle.api.file.Directory
import org.gradle.api.provider.Provider

/**
 * Configures what the API compatibility gate compares and when it fails, independently of which
 * jars it compares: the caller wires `oldArchives`/`oldClasspath` and `newArchives`/`newClasspath`.
 *
 * Kept apart from the `:testng` wiring (merged jar, baseline resolution, build parameters) so a
 * fixture build can apply the exact same gate to two jars of its own.
 *
 * - `protected` members count: TestNG's base classes and listeners are meant to be subclassed.
 * - Missing classes are never ignored, so an incomplete classpath fails instead of passing.
 * - `onlyModified` drops unchanged classes and members only; new, removed and modified ones all
 *   stay in the report, so additions to the API remain visible. (`onlyBinaryIncompatibleModified`
 *   would drop the additions and every source-only break.)
 * - The stock reports stay as japicmp writes them. They flag binary and source compatibility per
 *   class, but list neither kind on its own. The rich report, `summary.md`, lists each kind.
 * - The rules of the rich report decide: [AcceptedApiBreaksRule]. When [blocking], a binary or a
 *   source incompatibility fails the task, after every report is written.
 *
 * @param blocking whether an incompatibility fails the task (false: report only).
 * @param packages packages to compare, each matched exactly (the plugin does not descend into
 *   sub-packages); empty compares every class. Classes outside them must still be on the
 *   classpaths, since japicmp loads them when an included class extends or uses them.
 * @param reportDirectory where `summary.md`, `index.html`, `report.md` and `report.xml` are written.
 * @param osgiExportedPackages packages exported through OSGi `Export-Package`; when given, each
 *   summary row says whether its class's package is one of them. Null leaves the column out.
 * @param acceptedBreaks breaks that the gate accepts. Every other break still fails. An entry that
 *   matches no break fails too, so the list cannot go stale. The summary lists what it accepted. A
 *   `methodExcludes` or `classExcludes` entry would hide the break from the report instead.
 */
fun JapicmpTask.configureApiCompatibilityGate(
    blocking: Boolean,
    packages: Provider<List<String>>,
    reportDirectory: Provider<Directory>,
    osgiExportedPackages: Provider<List<String>>? = null,
    acceptedBreaks: List<AcceptedApiBreak> = emptyList(),
) {
    accessModifier.set("protected")
    ignoreMissingClasses.set(false)
    includeSynthetic.set(false)
    onlyModified.set(true)
    onlyBinaryIncompatibleModified.set(false)
    packageIncludes.set(packages)

    // The rules below decide. These two would also fail on the accepted breaks.
    failOnModification.set(false)
    failOnSourceIncompatibility.set(false)

    htmlOutputFile.set(reportDirectory.map { it.file("index.html") })
    mdOutputFile.set(reportDirectory.map { it.file("report.md") })
    xmlOutputFile.set(reportDirectory.map { it.file("report.xml") })

    richReport {
        destinationDir.set(reportDirectory)
        reportName.set("summary.md")
        renderer(ApiCompatibilitySummary::class.java)
        addRule(ChangedClassesRule::class.java)
        // The arguments are inputs of the task, so a cached report-only run does not satisfy a
        // blocking one. The packages come from the jars: they are known only when the task runs.
        val policy = { packages: List<String>? ->
            PostProcessRuleConfiguration(
                AcceptedApiBreaksRule::class.java,
                AcceptedApiBreaksRule.arguments(blocking, packages, acceptedBreaks),
            )
        }
        if (osgiExportedPackages == null) rules.add(policy(null)) else rules.add(osgiExportedPackages.map(policy))
    }
}

/**
 * The packages a jar lists in its OSGi `Export-Package` header, without their attributes.
 *
 * A comma inside a quoted value, such as `uses:="a,b"`, does not separate two packages.
 */
fun exportedPackages(jar: File): List<String> =
    JarFile(jar).use { it.manifest?.mainAttributes?.getValue("Export-Package") }
        .orEmpty()
        .split(COMMA_OUTSIDE_QUOTES)
        .map { it.substringBefore(";").trim() }
        .filter(String::isNotEmpty)

// A comma followed by an even number of quotes up to the end of the header.
private val COMMA_OUTSIDE_QUOTES = Regex(""",(?=(?:[^"]*"[^"]*")*[^"]*$)""")
