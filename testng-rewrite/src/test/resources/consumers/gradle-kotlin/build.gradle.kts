plugins {
    id("org.openrewrite.rewrite") version "7.39.0"
}

allprojects {
    repositories {
        mavenCentral()
        providers.gradleProperty("testngRepositories").get().split(File.pathSeparator).forEach {
            maven(uri(file(it)))
        }
    }
}

dependencies {
    rewrite("org.testng:testng-rewrite:${providers.gradleProperty("testngVersion").get()}")
}

rewrite {
    activeRecipe("org.testng.rewrite.MigrateToTestNG8")
}

subprojects {
    apply(plugin = "java")

    configure<JavaPluginExtension> {
        toolchain.languageVersion = JavaLanguageVersion.of(17)
    }

    tasks.withType<Test>().configureEach {
        useTestNG()
    }
}
