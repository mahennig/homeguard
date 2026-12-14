plugins {
    `java-library`
}

dependencies {
    api(enforcedPlatform(libs.quarkus.bom))
    api(libs.quarkus.arc)

    testImplementation(libs.junit.jupiter)
    testImplementation(libs.assertj)
    testRuntimeOnly(libs.junit.platform.launcher)
}
