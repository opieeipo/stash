plugins {
    application
    id("org.openjfx.javafxplugin") version "0.1.0"
}

javafx {
    version = "21.0.5"
    modules = listOf("javafx.controls")
}

dependencies {
    // Parses the CLI's --json output. Deliberately NO dependency on stash-core or stash-cli:
    // the GUI is a subprocess facade and must never link the crypto.
    implementation(libs.jackson.databind)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.assertj)
    testRuntimeOnly(libs.junit.platform.launcher)
}

application {
    applicationName = "stash-gui"
    mainClass = "io.github.opieeipo.stash.gui.Launcher"
}

val cliFatJar = project(":stash-cli").layout.buildDirectory.file("libs/stash-${version}-all.jar")

// Dev convenience: `./gradlew :stash-gui:run` builds the CLI jar and points the GUI at it.
tasks.named<JavaExec>("run") {
    dependsOn(":stash-cli:fatJar")
    systemProperty("stash.cli.jar", cliFatJar.get().asFile.absolutePath)
    if (System.getProperty("os.name").lowercase().contains("mac")) {
        // Bare `java` processes show "java" in the macOS menu bar/dock; the packaged .app
        // gets its name from CFBundleName, so this only matters for dev runs.
        jvmArgs("-Xdock:name=Stash", "-Xdock:icon=${projectDir}/packaging/stash-512.png")
    }
}

// The client integration test drives the real CLI jar as a subprocess.
tasks.test {
    dependsOn(":stash-cli:fatJar")
    systemProperty("stash.cli.jar", cliFatJar.get().asFile.absolutePath)
}
