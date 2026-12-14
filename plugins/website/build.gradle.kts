plugins {
    `java-library`
}

dependencies {
    implementation(project(":core"))
    implementation(libs.jsoup)
    implementation(libs.dnsjava)
    implementation(libs.guava)

    testImplementation(testFixtures(project(":core")))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.assertj)
    testImplementation(libs.wiremock)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    // WireMock's self-signed certificate does not name "localhost"; only the test HTTP client skips that check
    systemProperty("jdk.internal.httpclient.disableHostnameVerification", "true")
}
