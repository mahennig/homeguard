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
        }
    }
}
