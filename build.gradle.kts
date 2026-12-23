plugins {
    alias(libs.plugins.quarkus) apply false
}

subprojects {
    group = "com.markushennig.homeguard"
    version = "0.1.0-SNAPSHOT"

    plugins.withType<JavaPlugin> {
        extensions.configure<JavaPluginExtension> {
            // Bytecode level is fixed at 21 (see CLAUDE.md); any newer JDK may run the build.
            sourceCompatibility = JavaVersion.VERSION_21
            targetCompatibility = JavaVersion.VERSION_21
        }

        tasks.withType<JavaCompile>().configureEach {
            options.encoding = "UTF-8"
            options.release.set(21)
            // Keep parameter names: Quarkus REST and CDI rely on them
            options.compilerArgs.addAll(listOf("-parameters", "-Xlint:all,-processing,-serial,-classfile", "-Werror"))
        }

        tasks.withType<Test>().configureEach {
            useJUnitPlatform()
            jvmArgs("-Duser.language=en", "-Duser.country=US")
            systemProperty("java.util.logging.manager", "org.jboss.logmanager.LogManager")
            testLogging {
                events("failed", "skipped")
                exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            }
            // One line per test class, so that the CI log shows whether the integration tests really ran
            addTestListener(object : TestListener {
                override fun beforeSuite(suite: TestDescriptor) = Unit
                override fun beforeTest(test: TestDescriptor) = Unit
                override fun afterTest(test: TestDescriptor, result: TestResult) = Unit
                override fun afterSuite(suite: TestDescriptor, result: TestResult) {
                    if (suite.className != null && suite.parent?.className == null) {
                        logger.lifecycle("${suite.className}: ${result.testCount} tests, "
                                + "${result.failedTestCount} failed, ${result.skippedTestCount} skipped")
                    }
                }
            })
        }
    }
}
