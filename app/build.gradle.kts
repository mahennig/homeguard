plugins {
    java
    alias(libs.plugins.quarkus)
}

dependencies {
    implementation(enforcedPlatform(libs.quarkus.bom))
    implementation(project(":core"))
    implementation(libs.quarkus.arc)
    implementation(libs.quarkus.rest)
    implementation(libs.quarkus.smallrye.health)

    testImplementation(libs.quarkus.junit)
    testImplementation(libs.rest.assured)
    testImplementation(libs.assertj)
}
