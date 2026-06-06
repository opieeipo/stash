plugins {
    `java-library`
}

dependencies {
    api(libs.jackson.databind)
    implementation(libs.jackson.jsr310)
    implementation(libs.bouncycastle.prov)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.assertj)
    testRuntimeOnly(libs.junit.platform.launcher)
}
