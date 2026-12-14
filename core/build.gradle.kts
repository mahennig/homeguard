plugins {
    `java-library`
    `java-test-fixtures`
}

dependencies {
    api(enforcedPlatform(libs.quarkus.bom))
    api(libs.quarkus.arc)
    api(libs.jackson.databind)
    implementation(libs.jackson.yaml)
    implementation(libs.json.schema.validator)

    testImplementation(libs.junit.jupiter)
    testImplementation(libs.assertj)
    testImplementation(libs.wiremock)
    testRuntimeOnly(libs.junit.platform.launcher)
}

// The schema has a single source of truth in config/; ship a copy on the classpath
tasks.processResources {
    from(rootProject.file("config/inventory.schema.json")) {
        into("homeguard")
    }
}
