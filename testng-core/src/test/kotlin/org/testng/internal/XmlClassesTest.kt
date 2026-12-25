package org.testng.internal

import org.assertj.core.api.Assertions.assertThat
import org.testng.Reporter
import org.testng.annotations.DataProvider
import org.testng.annotations.Test
import org.testng.internal.samples.classhelper.issue1339.BabyPandaSample
import org.testng.internal.samples.classhelper.issue1456.TestClassSample
import org.testng.xml.XmlClass
import org.testng.xml.XmlSuite
import org.testng.xml.XmlTest
import kotlin.reflect.KClass

class XmlClassesTest {

    @Test(dataProvider = "testDataProvider")
    fun runFindClassesInSameTestScenarios(
        scenarioName: String,//This parameter will help us differentiate scenarios in reports
        classToBeFound: KClass<*>,
        expectedCount: Int, vararg classes: KClass<*>,
    ) {
        Reporter.log("Running Scenario $scenarioName")
        val xmlSuite = XmlSuite().apply {
            name = "xml_suite"
        }
        listOf("test1", "test2", "test3").forEach {
            xmlSuite.addXmlTest(it, *classes)
        }
        val xmlClasses = XmlClasses.findClassesInSameTest(classToBeFound.java, xmlSuite)
        assertThat(xmlClasses).hasSize(expectedCount)
    }

    @DataProvider(name = "testDataProvider")
    fun testDataProvider(): Array<Array<Any>> {
        return arrayOf(
            arrayOf("FindClassInSameTest", TestClassSample::class, 1, TestClassSample::class),
            arrayOf(
                "FindClassesInSameTest",
                TestClassSample::class, 2, TestClassSample::class, BabyPandaSample::class
            ),
        )
    }

    private fun XmlSuite.addXmlTest(testName: String, vararg clazz: KClass<*>): XmlSuite {
        XmlTest(this).apply {
            name = testName
            xmlClasses = newXmlClasses(*clazz)
        }
        return this
    }

    private fun newXmlClasses(vararg classes: KClass<*>): List<XmlClass> {
        return classes.map {
            XmlClass(it.java)
        }.toList()
    }
}
