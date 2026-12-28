package buildlogic

import java.io.File
import java.util.jar.Attributes
import java.util.jar.JarOutputStream
import java.util.jar.Manifest
import org.assertj.core.api.Assertions.assertThat
import org.testng.annotations.Test

/** [exportedPackages] reads the package names of an OSGi `Export-Package` header. */
class ExportedPackagesTest {
    @Test
    fun dropsTheAttributesOfEachPackage() {
        val jar = jarWithExportPackage("org.testng;version=\"7.13.0\",org.testng.xml;version=\"7.13.0\"")
        assertThat(exportedPackages(jar)).containsExactly("org.testng", "org.testng.xml")
    }

    @Test
    fun keepsACommaInsideAQuotedDirective() {
        val jar = jarWithExportPackage("org.testng;uses:=\"org.testng.xml,org.testng.internal\",org.testng.xml")
        assertThat(exportedPackages(jar)).containsExactly("org.testng", "org.testng.xml")
    }

    @Test
    fun anEmptyHeaderExportsNothing() {
        assertThat(exportedPackages(jarWithExportPackage(""))).isEmpty()
    }

    @Test
    fun aJarWithoutTheHeaderExportsNothing() {
        assertThat(exportedPackages(jarWithExportPackage(null))).isEmpty()
    }

    private fun jarWithExportPackage(header: String?): File {
        val manifest = Manifest()
        manifest.mainAttributes[Attributes.Name.MANIFEST_VERSION] = "1.0"
        header?.let { manifest.mainAttributes.putValue("Export-Package", it) }
        val jar = File.createTempFile("exported-packages", ".jar")
        jar.deleteOnExit()
        JarOutputStream(jar.outputStream(), manifest).close()
        return jar
    }
}
