package buildlogic

import org.testng.Assert.assertEquals
import org.testng.Assert.assertThrows
import org.testng.annotations.DataProvider
import org.testng.annotations.Test

/** [osgiVersion] turns a project version into a `Bundle-Version`. */
class OsgiVersionTest {
    @DataProvider
    fun versions(): Array<Array<Any>> = arrayOf(
        arrayOf("8.0.0", "8.0.0"),
        arrayOf("8.0.0-SNAPSHOT", "8.0.0"),
        arrayOf("8.0.0-beta1", "8.0.0.beta1"),
        arrayOf("8.0.0-beta1-SNAPSHOT", "8.0.0.beta1"),
        arrayOf("8.0.0-rc-1", "8.0.0.rc-1"),
    )

    @Test(dataProvider = "versions")
    fun separatesTheQualifierWithADot(projectVersion: String, expected: String) {
        assertEquals(osgiVersion(projectVersion), expected)
    }

    @Test
    fun refusesAVersionThatOsgiCannotRead() {
        assertThrows(IllegalArgumentException::class.java) { osgiVersion("8.0-beta1") }
        assertThrows(IllegalArgumentException::class.java) { osgiVersion("8.0.0-beta.1") }
    }
}
