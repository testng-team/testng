package buildlogic

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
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
        assertThat(osgiVersion(projectVersion)).isEqualTo(expected)
    }

    @Test
    fun refusesAVersionThatOsgiCannotRead() {
        assertThatThrownBy { osgiVersion("8.0-beta1") }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { osgiVersion("8.0.0-beta.1") }.isInstanceOf(IllegalArgumentException::class.java)
    }
}
