plugins {
    java
    alias(libs.plugins.quarkus)
}

dependencies {
    implementation(enforcedPlatform(libs.quarkus.bom))
    implementation(project(":core"))
    implementation(project(":plugins:mail"))
    implementation(project(":plugins:website"))
    implementation(project(":plugins:fritzbox"))
    implementation(project(":plugins:github"))
    implementation(project(":plugins:tailscale"))
    implementation(project(":plugins:cloudflare"))
    implementation(project(":plugins:hibp"))
    implementation(project(":plugins:windows-agent"))
    implementation(project(":plugins:synology"))
    implementation(libs.quarkus.arc)
    implementation(libs.quarkus.rest)
    implementation(libs.quarkus.smallrye.health)
    implementation(libs.quarkus.hibernate.orm.panache)
    implementation(libs.quarkus.jdbc.postgresql)
    implementation(libs.quarkus.flyway)
    implementation(libs.quarkus.scheduler)
    implementation(libs.quarkus.qute)
    implementation(libs.quarkus.container.image.jib)
    implementation(libs.flyway.postgresql)

    testImplementation(libs.quarkus.junit)
    testImplementation(libs.rest.assured)
    testImplementation(libs.assertj)
    testImplementation(libs.greenmail)
    testImplementation(libs.wiremock)
}

// Quarkus integration tests (*IT) need PostgreSQL: Dev Services (Docker) or QUARKUS_DATASOURCE_JDBC_URL.
// Without either they are skipped locally with a warning; in CI they always run.
val databaseAvailable = System.getenv("CI") != null ||
    System.getenv("QUARKUS_DATASOURCE_JDBC_URL") != null ||
    System.getenv("DOCKER_HOST") != null ||
    file("/var/run/docker.sock").exists() ||
    File("""\\.\pipe\docker_engine""").exists()

tasks.test {
    if (!databaseAvailable) {
        exclude("**/*IT.class")
        failOnNoDiscoveredTests = false
        doFirst {
            logger.warn("No Docker and no QUARKUS_DATASOURCE_JDBC_URL: skipping Quarkus integration tests (*IT)")
        }
    }
}
