package buildlogic

import japicmp.model.JApiBehavior
import japicmp.model.JApiClass
import japicmp.model.JApiCompatibility
import japicmp.model.JApiCompatibilityChange
import japicmp.model.JApiCompatibilityChangeType
import japicmp.model.JApiMethod
import java.io.File
import javassist.CtClass
import me.champeau.gradle.japicmp.report.AbstractContextAwareViolationRule
import me.champeau.gradle.japicmp.report.PostProcessViolationsRule
import me.champeau.gradle.japicmp.report.RichReportData
import me.champeau.gradle.japicmp.report.RichReportRenderer
import me.champeau.gradle.japicmp.report.Severity
import me.champeau.gradle.japicmp.report.Violation
import me.champeau.gradle.japicmp.report.ViolationCheckContextWithViolations
import org.gradle.api.GradleException
import org.slf4j.LoggerFactory

// TestNG's policy on top of japicmp: which breaks from the baseline are accepted. The classes below
// run in the japicmp worker, on japicmp's own model of the two jars.

/**
 * One break from the baseline that the gate accepts.
 *
 * @param className the binary name of the class, `$` separated for a nested class.
 * @param change the japicmp change type. `CLASS_REMOVED` covers the whole class: its members, its
 *   supertypes and its nested classes that are removed too.
 * @param pullRequest the pull request that makes the break, for example `#1234`.
 * @param element what breaks in the class, the class itself by default.
 * @param notDeprecatedReason why the break is accepted although the baseline does not deprecate the
 *   element. The gate requires it in that case: users got no warning.
 */
data class AcceptedApiBreak(
    val className: String,
    val change: JApiCompatibilityChangeType,
    val pullRequest: String,
    val element: ApiElement = ApiElement.type(),
    val notDeprecatedReason: String? = null,
) {
    override fun toString() = "$className, $element, $change ($pullRequest)"
}

/** A class, or one of its members or supertypes, as japicmp identifies it. */
data class ApiElement(val kind: Kind, val name: String, val parameters: List<String>?) {
    enum class Kind { CLASS, CONSTRUCTOR, METHOD, FIELD, SUPERCLASS, INTERFACE }

    override fun toString() = listOf(kind.name.lowercase(), name).filter(String::isNotEmpty).joinToString(" ") +
        parameters?.joinToString(", ", "(", ")").orEmpty()

    /** Types are binary names, erased: `java.util.Map$Entry`, `int[]`. */
    companion object {
        fun type() = ApiElement(Kind.CLASS, "", null)
        fun constructor(vararg parameters: String) = ApiElement(Kind.CONSTRUCTOR, "", parameters.toList())
        fun method(name: String, vararg parameters: String) = ApiElement(Kind.METHOD, name, parameters.toList())
        fun field(name: String) = ApiElement(Kind.FIELD, name, null)
        fun superclass() = ApiElement(Kind.SUPERCLASS, "", null)
        fun implementedInterface(name: String) = ApiElement(Kind.INTERFACE, name, null)
    }
}

/**
 * One incompatible [change] of [element] in [type]: what a violation of the rich report points to.
 * A japicmp element can carry several changes, and the gate may accept only one of them.
 */
class ApiBreak(
    val type: JApiClass,
    val element: ApiElement,
    val change: JApiCompatibilityChange,
    deprecatedItself: Boolean,
    val osgiExported: Boolean?,
) : JApiCompatibility {
    val className: String = type.fullyQualifiedName

    /** The class and the classes that enclose it, from the `InnerClasses` attribute of the baseline. */
    private val enclosingClasses: List<CtClass> =
        generateSequence(type.oldClass.orElse(null)) { it.declaringClass }.toList()

    /**
     * Whether the baseline deprecates the element, its class, or a class that encloses it. By TestNG
     * policy, a deprecated class is enough warning for its members and its nested classes.
     */
    val deprecated = deprecatedItself || enclosingClasses.any { it.hasAnnotation(DEPRECATED) }

    fun isWithin(enclosing: String) = enclosingClasses.any { it.name == enclosing }

    override fun isBinaryCompatible() = change.isBinaryCompatible
    override fun isSourceCompatible() = change.isSourceCompatible
    override fun getCompatibilityChanges() = listOf(change)
    override fun toString() = "$className, $element, ${change.type}"
}

/** An accepted break that the gate refuses, because it is stale, wrong or not justified. */
class RefusedEntry(val entry: AcceptedApiBreak) : JApiCompatibility {
    override fun isBinaryCompatible() = true
    override fun isSourceCompatible() = true
    override fun getCompatibilityChanges() = emptyList<JApiCompatibilityChange>()
    override fun toString() = entry.toString()
}

/**
 * Hands the changed classes to [AcceptedApiBreaksRule]. japicmp calls it for each class and member
 * that the stock reports list: they filter japicmp's model in place, before the rules run.
 */
class ChangedClassesRule : AbstractContextAwareViolationRule() {
    override fun maybeViolation(member: JApiCompatibility): Violation? {
        if (member is JApiClass) {
            val seen = context.getUserData<List<JApiClass>?>(CHANGED_CLASSES).orEmpty()
            context.putUserData(CHANGED_CLASSES, seen + member)
        }
        return null
    }
}

/**
 * Records one violation for each break, `accepted` or not, and one for each refused entry.
 *
 * It runs after the classes because an entry may cover several of them, and because only the whole
 * comparison tells that an entry is stale. The plugin passes nothing but strings to a rule, hence
 * [arguments].
 */
class AcceptedApiBreaksRule(private val arguments: Map<String, String>) : PostProcessViolationsRule {
    override fun execute(context: ViolationCheckContextWithViolations) {
        val severity = Severity.valueOf(arguments.getValue("severity"))
        val exportedPackages = arguments["exportedPackages"]?.split(',')?.toSet()
        val breaks = context.getUserData<List<JApiClass>?>(CHANGED_CLASSES).orEmpty()
            .flatMap { it.breaks(exportedPackages) }
        val removedClasses = breaks.filter { it.change.type == JApiCompatibilityChangeType.CLASS_REMOVED }
            .map { it.className }.toSet()

        fun record(className: String, violation: Violation) {
            context.violations.getOrPut(className) { mutableListOf() }.add(violation)
        }

        val valid = mutableListOf<AcceptedApiBreak>()
        for (entry in entries(arguments)) {
            val named = breaks.firstOrNull { entry.names(it) }
            val problem = when {
                named == null -> "accepted break not found, remove it or correct it"
                !named.deprecated && entry.notDeprecatedReason.isNullOrBlank() ->
                    "accepted break of an element that the baseline does not deprecate, set notDeprecatedReason"
                else -> null
            }
            if (problem == null) {
                valid += entry
            } else {
                record(entry.className, Violation.any(RefusedEntry(entry), severity, problem))
            }
        }
        for (each in breaks) {
            val entry = valid.firstOrNull { it.names(each) || it.coversRemovalOf(each, removedClasses) }
            record(
                each.className,
                if (entry == null) {
                    Violation.any(each, severity, "is not compatible with the baseline")
                } else {
                    Violation.accept(each, listOfNotNull(entry.pullRequest, entry.notDeprecatedReason).joinToString(": "))
                }
            )
        }
    }

    private fun AcceptedApiBreak.names(other: ApiBreak) =
        className == other.className && element == other.element && change == other.change.type

    // Only the breaks of removed classes: never a regression of a class that is still there.
    private fun AcceptedApiBreak.coversRemovalOf(other: ApiBreak, removedClasses: Set<String>) =
        change == JApiCompatibilityChangeType.CLASS_REMOVED &&
            other.className in removedClasses &&
            other.isWithin(className)

    companion object {
        /** What the rule needs, as the plugin can pass it. */
        fun arguments(
            blocking: Boolean,
            exportedPackages: List<String>?,
            acceptedBreaks: List<AcceptedApiBreak>,
        ): Map<String, String> = buildMap {
            put("severity", (if (blocking) Severity.error else Severity.warning).name)
            exportedPackages?.let { put("exportedPackages", it.joinToString(",")) }
            put("entries", acceptedBreaks.size.toString())
            acceptedBreaks.forEachIndexed { index, entry ->
                put("$index.className", entry.className)
                put("$index.change", entry.change.name)
                put("$index.pullRequest", entry.pullRequest)
                put("$index.kind", entry.element.kind.name)
                put("$index.name", entry.element.name)
                entry.element.parameters?.let { put("$index.parameters", it.joinToString(",")) }
                entry.notDeprecatedReason?.let { put("$index.notDeprecatedReason", it) }
            }
        }

        private fun entries(arguments: Map<String, String>) = List(arguments.getValue("entries").toInt()) { index ->
            AcceptedApiBreak(
                className = arguments.getValue("$index.className"),
                change = JApiCompatibilityChangeType.valueOf(arguments.getValue("$index.change")),
                pullRequest = arguments.getValue("$index.pullRequest"),
                element = ApiElement(
                    kind = ApiElement.Kind.valueOf(arguments.getValue("$index.kind")),
                    name = arguments.getValue("$index.name"),
                    parameters = arguments["$index.parameters"]?.split(',')?.filter(String::isNotEmpty),
                ),
                notDeprecatedReason = arguments["$index.notDeprecatedReason"],
            )
        }
    }
}

/** Writes the incompatibilities and the accepted breaks as Markdown, then fails on an `error`. */
class ApiCompatibilitySummary : RichReportRenderer {
    override fun render(report: File, data: RichReportData) {
        val violations = data.violations.values.flatten()
        val (accepted, refused) = violations.filter { it.member is ApiBreak }.partition { it.severity == Severity.accepted }
        val entries = violations.filter { it.member is RefusedEntry }
        val binary = refused.filter { !it.member.isBinaryCompatible }
        val source = refused.filter { !it.member.isSourceCompatible }

        report.writeText(
            buildString {
                append("# API compatibility summary\n\n")
                section("Binary incompatibilities", binary)
                section("Source incompatibilities", source)
                if (entries.isNotEmpty()) {
                    append("## Accepted breaks to correct (${entries.size})\n\n")
                    entries.forEach { append("- ${it.humanExplanation}: `${it.member}`\n") }
                    append("\n")
                }
                if (accepted.isNotEmpty()) section("Accepted breaks", accepted, "Accepted in")
            }
        )

        val messages = buildList {
            if (refused.isNotEmpty()) {
                add("${binary.size} binary and ${source.size} source incompatibilities, see ${report.toURI()}")
            }
            entries.mapTo(this) { "${it.humanExplanation}: ${it.member}" }
        }
        if (messages.isNotEmpty()) {
            val message = messages.joinToString("\n")
            // The plugin would fail on an error too, right after this. But plugin 0.4.6 builds its
            // message with a method that engine 1.0.0 no longer has (JApiCmpArchive.getFile() returning
            // a File), so the user would only see a NoSuchMethodError. Remove this throw when the
            // plugin has a fix: https://github.com/melix/japicmp-gradle-plugin/issues/95
            if (violations.any { it.severity == Severity.error }) {
                throw GradleException("API compatibility check failed: $message")
            }
            LoggerFactory.getLogger(ApiCompatibilitySummary::class.java).warn("API compatibility (report only): $message")
        }
    }

    private fun StringBuilder.section(title: String, violations: List<Violation>, explanation: String? = null) {
        append("## $title (${violations.size})\n\n")
        if (violations.isEmpty()) {
            append("None.\n\n")
            return
        }
        val osgi = violations.any { (it.member as ApiBreak).osgiExported != null }
        val columns = listOfNotNull(
            "Type", "Element", "Change", "OSGi-exported".takeIf { osgi }, "Deprecated in baseline", explanation,
        )
        row(columns)
        row(columns.map { "-".repeat(it.length) })
        for (violation in violations) {
            val each = violation.member as ApiBreak
            row(
                listOfNotNull(
                    "`${each.className}`", "`${each.element}`", each.change.type.name,
                    each.osgiExported?.yesOrNo(), each.deprecated.yesOrNo(),
                    violation.humanExplanation.takeIf { explanation != null },
                )
            )
        }
        append("\n")
    }

    private fun StringBuilder.row(cells: List<String>) {
        append(cells.joinToString(" | ", "| ", " |\n") { it.replace("|", "\\|") })
    }

    private fun Boolean.yesOrNo() = if (this) "yes" else "no"
}

private const val CHANGED_CLASSES = "buildlogic.changedClasses"
private const val DEPRECATED = "java.lang.Deprecated"

/** Every incompatible change of this class, its members and its supertypes. */
private fun JApiClass.breaks(exportedPackages: Set<String>?): List<ApiBreak> {
    val exported = exportedPackages?.contains(fullyQualifiedName.substringBeforeLast('.', ""))
    // The annotation comes from the baseline class file: japicmp's own list, which the stock reports
    // filter, no longer has an annotation that did not change.
    fun breaks(element: ApiElement, deprecated: Boolean, carriers: List<JApiCompatibility>) = carriers
        .flatMap { it.compatibilityChanges }
        .filter { !it.isBinaryCompatible || !it.isSourceCompatible }
        .map { ApiBreak(this, element, it, deprecated, exported) }

    // japicmp puts some changes on the parts of an element, such as a parameter whose generics change.
    fun JApiBehavior.parts() = listOf(this) + parameters + genericTemplates + listOfNotNull((this as? JApiMethod)?.returnType)
    fun JApiBehavior.types() = parameters.map { it.type }.toTypedArray()

    return breaks(ApiElement.type(), false, listOf(this, classFileFormatVersion) + genericTemplates) +
        breaks(ApiElement.superclass(), false, listOf(superclass)) +
        interfaces.flatMap { breaks(ApiElement.implementedInterface(it.fullyQualifiedName), false, listOf(it)) } +
        fields.flatMap { field ->
            val deprecated = field.oldFieldOptional.map { it.hasAnnotation(DEPRECATED) }.orElse(false)
            breaks(ApiElement.field(field.name), deprecated, listOf(field))
        } +
        constructors.flatMap { constructor ->
            val deprecated = constructor.oldConstructor.map { it.hasAnnotation(DEPRECATED) }.orElse(false)
            breaks(ApiElement.constructor(*constructor.types()), deprecated, constructor.parts())
        } +
        methods.flatMap { method ->
            val deprecated = method.oldMethod.map { it.hasAnnotation(DEPRECATED) }.orElse(false)
            breaks(ApiElement.method(method.name, *method.types()), deprecated, method.parts())
        }
}
