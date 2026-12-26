package buildlogic

private val OSGI_VERSION = Regex("""\d+\.\d+\.\d+(\.[A-Za-z0-9_-]+)?""")

/**
 * The `Bundle-Version` for a project version.
 *
 * OSGi separates the qualifier with a dot, and Maven with a hyphen: `8.0.0-beta1` is `8.0.0.beta1`
 * in OSGi. A framework refuses to install a bundle that has the Maven form. A snapshot has the
 * version of its release.
 */
fun osgiVersion(projectVersion: String): String {
    val version = projectVersion.removeSuffix("-SNAPSHOT").replaceFirst('-', '.')
    require(OSGI_VERSION.matches(version)) {
        "The project version $projectVersion has no OSGi form. Use major.minor.patch, " +
            "or major.minor.patch-qualifier."
    }
    return version
}
