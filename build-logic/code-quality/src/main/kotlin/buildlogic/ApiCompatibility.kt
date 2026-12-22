package buildlogic

import java.io.DataInputStream
import java.io.File
import java.io.Serializable
import java.util.jar.JarFile
import javassist.bytecode.AnnotationsAttribute
import javassist.bytecode.AttributeInfo
import javassist.bytecode.ClassFile
import javassist.bytecode.Descriptor
import javassist.bytecode.InnerClassesAttribute
import javassist.bytecode.MethodInfo
import javax.xml.parsers.DocumentBuilderFactory
import me.champeau.gradle.japicmp.JapicmpTask
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.Task
import org.gradle.api.file.Directory
import org.gradle.api.file.FileCollection
import org.gradle.api.file.RegularFile
import org.gradle.api.provider.Provider
import org.w3c.dom.Element
import org.w3c.dom.Node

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
 * - The stock reports flag binary and source compatibility per class, but list neither kind on
 *   its own, so a summary listing each is added to `report.md` and `index.html`.
 * - When [blocking], a binary or a source incompatibility fails the task. The gate fails after the
 *   summary is written, not inside the plugin's worker, so a red build still has the full report.
 *
 * @param blocking whether an incompatibility fails the task (false: report only).
 * @param packages packages to compare, each matched exactly (the plugin does not descend into
 *   sub-packages); empty compares every class. Classes outside them must still be on the
 *   classpaths, since japicmp loads them when an included class extends or uses them.
 * @param reportDirectory where `index.html`, `report.md` and `report.xml` are written.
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

    // Never inside the worker: it would fail before the summary below exists.
    failOnModification.set(false)
    failOnSourceIncompatibility.set(false)
    // The summary action is not an input of the task by itself, so a cached report-only run must
    // not satisfy a blocking one.
    inputs.property("failOnIncompatibility", blocking)
    inputs.property("acceptedBreaks", acceptedBreaks)

    htmlOutputFile.set(reportDirectory.map { it.file("index.html") })
    mdOutputFile.set(reportDirectory.map { it.file("report.md") })
    xmlOutputFile.set(reportDirectory.map { it.file("report.xml") })

    doLast(
        "summarise and gate API incompatibilities",
        ApiCompatibilitySummary(
            xmlOutputFile, mdOutputFile, htmlOutputFile, oldArchives, blocking, osgiExportedPackages, acceptedBreaks,
        ),
    )
}

/**
 * One break from the baseline that the gate accepts.
 *
 * @param className the binary name of the class, `$` separated for a nested class.
 * @param change the japicmp change type, for example `METHOD_REMOVED`. `CLASS_REMOVED` covers the
 *   whole class: its members, its supertypes and its nested classes.
 * @param pullRequest the pull request that makes the break, for example `#1234`.
 * @param element the element as the summary writes it, for example `method run(java.lang.String, int)`.
 * @param notDeprecatedReason why the break is accepted although the baseline does not deprecate the
 *   element. The gate requires it in that case: users got no warning.
 */
data class AcceptedApiBreak(
    val className: String,
    val change: String,
    val pullRequest: String,
    val element: String = "class",
    val notDeprecatedReason: String? = null,
) : Serializable {
    /**
     * Whether this entry matches [incompatibility]. `CLASS_REMOVED` covers every break of a class,
     * so it matches only breaks of the [removedClasses]: never a regression of a class still there.
     */
    fun matches(
        incompatibility: ApiIncompatibility,
        removedClasses: Set<String>,
        baseline: BaselineClasses,
    ): Boolean = when {
        change == "CLASS_REMOVED" ->
            element == "class" &&
                className in removedClasses &&
                incompatibility.className in removedClasses &&
                baseline.isWithin(incompatibility.className, className)
        else ->
            incompatibility.className == className &&
                incompatibility.element == element &&
                incompatibility.change == change
    }

    override fun toString() = "$className, $element, $change ($pullRequest)"

    private companion object {
        const val serialVersionUID = 1L
    }
}

/**
 * What the gate needs from the baseline classes, read from the bytecode: their `@Deprecated` elements
 * and their nesting. The japicmp report cannot answer: with `onlyModified`, it leaves out an
 * annotation that did not change. Nor can the name: `A$B` may be a class that is not nested in `A`.
 */
class BaselineClasses private constructor(classes: List<ClassFile>) {
    private val deprecated = classes.flatMapTo(mutableSetOf()) { type -> type.deprecatedElements().map { type.name to it } }
    private val outerClasses = classes.mapNotNull { type -> type.outerClass()?.let { type.name to it } }.toMap()

    /**
     * Whether [element] of [className], that class, or a class that encloses it is deprecated. By
     * TestNG policy, a deprecated class is enough warning for its members and its nested classes.
     */
    fun deprecates(className: String, element: String): Boolean =
        (className to element) in deprecated || withEnclosing(className).any { (it to "class") in deprecated }

    /** Whether [className] is [enclosing] or a class nested in it, at any depth. */
    fun isWithin(className: String, enclosing: String): Boolean = enclosing in withEnclosing(className)

    private fun withEnclosing(className: String) = generateSequence(className) { outerClasses[it] }

    companion object {
        /** Reads every class of [jars]. */
        fun of(jars: Iterable<File>) = BaselineClasses(jars.flatMap(::read))

        private fun read(jar: File): List<ClassFile> = JarFile(jar).use { file ->
            file.entries().asSequence()
                .filter { it.name.endsWith(".class") && !it.name.startsWith("META-INF/") }
                .map { entry -> file.getInputStream(entry).use { ClassFile(DataInputStream(it.buffered())) } }
                .toList()
        }

        private fun ClassFile.outerClass(): String? =
            (getAttribute(InnerClassesAttribute.tag) as InnerClassesAttribute?)?.let { nested ->
                (0 until nested.tableLength()).firstOrNull { nested.innerClass(it) == name }?.let(nested::outerClass)
            }

        private fun ClassFile.deprecatedElements() = buildList {
            if (attributes.areDeprecated()) add("class")
            fields.filter { it.attributes.areDeprecated() }.mapTo(this) { "field ${it.name}" }
            methods.filter { it.attributes.areDeprecated() }.mapTo(this) { describe(it) }
        }

        // The same text as Element.describe() gives for the report. These two functions are the only
        // places that know the text, which is the key of an accepted break.
        private fun ClassFile.describe(method: MethodInfo): String {
            val parameters = Descriptor.toString(method.descriptor).replace(",", ", ")
            // japicmp names the constructor of a nested class with its enclosing class: Outer$Nested.
            val kind = if (method.isConstructor) "constructor ${name.substringAfterLast('.')}" else "method ${method.name}"
            return kind + parameters
        }

        private fun List<AttributeInfo>.areDeprecated() = filterIsInstance<AnnotationsAttribute>()
            .any { it.getAnnotation("java.lang.Deprecated") != null }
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

/** One compatibility change japicmp found, on [element] of [className]. */
data class ApiIncompatibility(
    val className: String,
    val element: String,
    val change: String,
    val binaryCompatible: Boolean,
    val sourceCompatible: Boolean,
)

/** Every incompatible change of a japicmp XML report, in report order. */
fun readApiIncompatibilities(xmlReport: File): List<ApiIncompatibility> {
    val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xmlReport)
    val changes = document.getElementsByTagName("compatibilityChange")
    return (0 until changes.length)
        .map { changes.item(it) as Element }
        .filter { it.getAttribute("binaryCompatible") == "false" || it.getAttribute("sourceCompatible") == "false" }
        .map { change ->
            val owner = generateSequence(change.parentNode) { it.parentNode }
                .filterIsInstance<Element>()
                .first { it.tagName in OWNERS }
            val type = generateSequence<Node>(owner) { it.parentNode }
                .filterIsInstance<Element>()
                .first { it.tagName == "class" }
            ApiIncompatibility(
                className = type.getAttribute("fullyQualifiedName"),
                element = owner.describe(),
                change = change.getAttribute("type"),
                binaryCompatible = change.getAttribute("binaryCompatible") != "false",
                sourceCompatible = change.getAttribute("sourceCompatible") != "false",
            )
        }
}

/** Whether a japicmp XML report lists any class, that is, with `onlyModified`, any changed class. */
fun hasChangedClasses(xmlReport: File): Boolean =
    DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xmlReport)
        .getElementsByTagName("class").length > 0

private val OWNERS = setOf("class", "constructor", "method", "field", "superclass", "interface", "annotation")

private fun Element.describe(): String = when (tagName) {
    "class" -> "class"
    "method", "constructor" -> {
        val parameters = getElementsByTagName("parameter")
        val types = (0 until parameters.length)
            .map { parameters.item(it) as Element }
            .filter { it.parentNode.parentNode == this }
            .joinToString(", ") { it.getAttribute("type") }
        "$tagName ${getAttribute("name")}($types)"
    }
    "field" -> "field ${getAttribute("name")}"
    "superclass" -> "superclass ${getAttribute("superclassOld")} -> ${getAttribute("superclassNew")}"
    "interface" -> "interface ${getAttribute("fullyQualifiedName")}"
    else -> "annotation ${getAttribute("fullyQualifiedName")}"
}

/**
 * The binary and source sections, as Markdown.
 *
 * @param osgiExportedPackages when given, each row says whether its class's package is one of
 *   them, in an `OSGi-exported` column; when null, the column is left out.
 * @param baseline when given, each row says whether the baseline deprecates its element, in a
 *   `Deprecated in baseline` column; when null, the column is left out.
 * @param accepted the breaks that the gate accepts, listed in a section of their own when any.
 */
fun apiIncompatibilitySummaryMarkdown(
    incompatibilities: List<ApiIncompatibility>,
    osgiExportedPackages: List<String>? = null,
    baseline: BaselineClasses? = null,
    accepted: List<ApiIncompatibility> = emptyList(),
): String = buildString {
    val osgi = osgiExportedPackages?.toSet()
    for ((title, selected) in sections(incompatibilities, accepted)) {
        append("## $title (${selected.size})\n\n")
        if (selected.isEmpty()) {
            append("None.\n\n")
            continue
        }
        append("| Type | Element | Change |")
        if (osgi != null) append(" OSGi-exported |")
        if (baseline != null) append(" Deprecated in baseline |")
        append("\n|------|---------|--------|")
        if (osgi != null) append("---------------|")
        if (baseline != null) append("------------------------|")
        append("\n")
        for (it in selected) {
            append("| `${it.className}` | `${it.element}` | ${it.change} |")
            if (osgi != null) append(" ${it.exportedFlag(osgi)} |")
            if (baseline != null) append(" ${it.deprecatedFlag(baseline)} |")
            append("\n")
        }
        append("\n")
    }
}

/**
 * The binary and source sections, as HTML.
 *
 * The parameters are those of [apiIncompatibilitySummaryMarkdown].
 */
fun apiIncompatibilitySummaryHtml(
    incompatibilities: List<ApiIncompatibility>,
    osgiExportedPackages: List<String>? = null,
    baseline: BaselineClasses? = null,
    accepted: List<ApiIncompatibility> = emptyList(),
): String = buildString {
    val osgi = osgiExportedPackages?.toSet()
    // The report lays its sections out in a grid, which a long signature would widen past the page.
    append("<div class=\"incompatibility-summary\" style=\"min-width: 0; overflow-wrap: anywhere\">\n")
    for ((title, selected) in sections(incompatibilities, accepted)) {
        append("<h2>${title.escapeHtml()} (${selected.size})</h2>\n")
        if (selected.isEmpty()) {
            append("<p>None.</p>\n")
            continue
        }
        append("<table>\n<tr><th>Type</th><th>Element</th><th>Change</th>")
        if (osgi != null) append("<th>OSGi-exported</th>")
        if (baseline != null) append("<th>Deprecated in baseline</th>")
        append("</tr>\n")
        for (it in selected) {
            append("<tr><td><code>${it.className.escapeHtml()}</code></td>")
            append("<td><code>${it.element.escapeHtml()}</code></td><td>${it.change.escapeHtml()}</td>")
            if (osgi != null) append("<td>${it.exportedFlag(osgi)}</td>")
            if (baseline != null) append("<td>${it.deprecatedFlag(baseline)}</td>")
            append("</tr>\n")
        }
        append("</table>\n")
    }
    append("</div>\n")
}

/** `yes` when this class's package (nested classes included, `$` separated) is exported, else `no`. */
private fun ApiIncompatibility.exportedFlag(exported: Set<String>) =
    if (className.substringBeforeLast('.', "") in exported) "yes" else "no"

private fun ApiIncompatibility.deprecatedFlag(baseline: BaselineClasses) =
    if (baseline.deprecates(className, element)) "yes" else "no"

private fun sections(incompatibilities: List<ApiIncompatibility>, accepted: List<ApiIncompatibility>) = listOfNotNull(
    "Binary incompatibilities" to incompatibilities.filter { !it.binaryCompatible },
    "Source incompatibilities" to incompatibilities.filter { !it.sourceCompatible },
    ("Accepted breaks" to accepted).takeIf { accepted.isNotEmpty() },
)

private fun String.escapeHtml() =
    replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

/**
 * Adds the binary and source sections to the stock Markdown and HTML reports, then fails when
 * [blocking] and any incompatibility is left. A class rather than a lambda, so the task stays
 * cacheable.
 */
class ApiCompatibilitySummary(
    private val xmlReport: Provider<RegularFile>,
    private val markdownReport: Provider<RegularFile>,
    private val htmlReport: Provider<RegularFile>,
    private val baselineJars: FileCollection,
    private val blocking: Boolean,
    private val osgiExportedPackages: Provider<List<String>>? = null,
    private val acceptedBreaks: List<AcceptedApiBreak> = emptyList(),
) : Action<Task> {
    override fun execute(task: Task) {
        val xml = xmlReport.get().asFile
        val found = readApiIncompatibilities(xml)
        val removedClasses = found.filter { it.change == "CLASS_REMOVED" }.map { it.className }.toSet()
        val baseline = BaselineClasses.of(baselineJars)
        // An entry without the reason it needs accepts nothing: the reports must not list its break
        // as accepted when the gate refuses it.
        val (justified, unjustified) = acceptedBreaks.partition {
            !it.notDeprecatedReason.isNullOrBlank() || baseline.deprecates(it.className, it.element)
        }
        val (accepted, incompatibilities) = found.partition { each -> justified.any { it.matches(each, removedClasses, baseline) } }
        val osgi = osgiExportedPackages?.get()
        // With onlyModified, the stock Markdown report writes no results when no class changed; the
        // summary then goes before its footer.
        val unchanged = !hasChangedClasses(xml)

        val markdown = markdownReport.get().asFile
        markdown.writeText(
            markdown.readText().insertBefore(
                "\n## Results",
                "\n___\n".takeIf { unchanged },
                "\n" + apiIncompatibilitySummaryMarkdown(incompatibilities, osgi, baseline, accepted),
            )
        )
        val html = htmlReport.get().asFile
        html.writeText(
            html.readText().insertBefore(
                // The search and filter bar, which the stock report writes even when no class
                // changed: the summary goes above it, because the filters do not apply to it.
                "<div class=\"toolbar\"",
                null,
                apiIncompatibilitySummaryHtml(incompatibilities, osgi, baseline, accepted),
            )
        )

        val binary = incompatibilities.count { !it.binaryCompatible }
        val source = incompatibilities.count { !it.sourceCompatible }
        val problems = buildList {
            if (binary + source > 0) {
                add("$binary binary and $source source incompatibilities, see ${markdown.toURI()}")
            }
            for (entry in acceptedBreaks) {
                if (found.none { entry.matches(it, removedClasses, baseline) }) {
                    add("accepted break not found, remove it or correct it: $entry")
                } else if (entry in unjustified) {
                    add("accepted break of an element that the baseline does not deprecate, set notDeprecatedReason: $entry")
                }
            }
        }
        if (problems.isEmpty()) {
            return
        }
        val message = problems.joinToString("\n")
        if (blocking) {
            throw GradleException("API compatibility check failed: $message")
        }
        task.logger.warn("API compatibility (report only): $message")
    }

    /**
     * Inserts [text] before the first [anchor], or before the last [fallback] when [anchor] is
     * missing and a fallback is given. Fails rather than drop the section when the stock report
     * changes its layout.
     */
    private fun String.insertBefore(anchor: String, fallback: String?, text: String): String {
        val at = indexOf(anchor).takeIf { it >= 0 }
            ?: fallback?.let { lastIndexOf(it) }?.takeIf { it >= 0 }
            ?: throw GradleException("japicmp report layout changed: '${fallback ?: anchor}' not found")
        return substring(0, at) + text + substring(at)
    }
}
