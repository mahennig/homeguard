plugins {
    `java-library`
}

dependencies {
    implementation(project(":core"))
    implementation(libs.angus.mail)

    testImplementation(libs.junit.jupiter)
    testImplementation(libs.assertj)
    testImplementation(libs.greenmail)
    testRuntimeOnly(libs.junit.platform.launcher)
}
