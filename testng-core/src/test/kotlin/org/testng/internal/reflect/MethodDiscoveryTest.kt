package org.testng.internal.reflect

import org.assertj.core.api.Assertions.assertThat
import org.testng.Reporter
import org.testng.annotations.DataProvider
import org.testng.annotations.Test
import org.testng.internal.samples.classhelper.issue1339.BabyPandaSample
import org.testng.internal.samples.classhelper.issue1339.LittlePandaSample
import org.testng.internal.samples.classhelper.misamples.AbstractMovesSample
import org.testng.internal.samples.classhelper.misamples.BatmanSample
import org.testng.internal.samples.classhelper.misamples.JohnTravoltaMovesSample
import org.testng.internal.samples.classhelper.misamples.MickJaggerSample
import kotlin.reflect.KClass

class MethodDiscoveryTest {

    private val defaultMethods = listOf("announcer", "announcer", "inheritable", "inheritable")

    @Test(dataProvider = "scenariosData")
    fun runAvailableMethodsScenarios(
        scenarioName: String,//This parameter will help us differentiate scenarios in reports
        expected: List<String>,
        whichClass: KClass<*>
    ) {
        Reporter.log("Running Scenario $scenarioName")
        val actual = MethodDiscovery.getAvailableMethods(whichClass.java)
            .filter {
                //jacocoInit() is something that Gradle adds. So filter it out.
                !"\$jacocoInit".contentEquals(it.name)
            }
            .map {
                it.name
            }.toList()
        assertThat(actual).containsAll(expected)
    }

    @DataProvider(name = "scenariosData")
    fun scenariosData(): Array<Array<Any>> {
        return arrayOf(
            arrayOf("AllAvailableMethods", defaultMethods, LittlePandaSample::class),
            arrayOf(
                "AvailableMethodsWhenOverridingIsInvolved",
                defaultMethods + listOf("equals", "hashCode", "toString"),
                BabyPandaSample::class
            ),
        )
    }

    @Test
    fun availableMethodsReuseTheSameHandlesOnRepeatedLookups() {
        val first = methodHandles(BabyPandaSample::class)
        val second = methodHandles(BabyPandaSample::class)
        assertThat(first.keys).isEqualTo(second.keys)
        first.forEach { (key, method) ->
            assertThat(second[key])
                .withFailMessage("repeated lookup must reuse the Method handle for $key")
                .isSameAs(method)
        }
    }

    @Test
    fun availableMethodsReturnsADefensiveCopy() {
        val first = MethodDiscovery.getAvailableMethods(LittlePandaSample::class.java)
        assertThat(first).isNotEmpty()
        first.clear()
        assertThat(MethodDiscovery.getAvailableMethods(LittlePandaSample::class.java)).isNotEmpty()
    }

    private fun methodHandles(type: KClass<*>): Map<String, java.lang.reflect.Method> {
        return MethodDiscovery.getAvailableMethods(type.java)
            .filter { !"\$jacocoInit".contentEquals(it.name) }
            .associateBy { it.declaringClass.name + "." + it.name + it.parameterTypes.contentToString() }
    }

    @Test(dataProvider = "data")
    fun testWithDefaultMethodsBeingOverridden(
        cls: KClass<*>, expectedCount: Int, vararg expected: String
    ) {
        val methods = MethodDiscovery.getAvailableMethodsExcludingDefaults(cls.java)
            .map {
                it.declaringClass.name + "." + it.name
            }
        assertThat(methods).hasSize(expectedCount)
        assertThat(methods).contains(*expected)
    }

    @DataProvider(name = "data")
    fun getTestData(): Array<Array<Any>> {
        return arrayOf(
            arrayOf(MickJaggerSample::class, 1, MickJaggerSample::class.java.name + ".dance"),
            arrayOf(
                JohnTravoltaMovesSample::class,
                2,
                JohnTravoltaMovesSample::class.java.name + ".walk",
                AbstractMovesSample::class.java.name + ".dance"
            ),
            arrayOf(
                BatmanSample::class,
                3,
                BatmanSample::class.java.name + ".fly",
                BatmanSample::class.java.name + ".liftWeights",
                BatmanSample::class.java.name + ".yellSlogan"
            )
        )
    }
}
