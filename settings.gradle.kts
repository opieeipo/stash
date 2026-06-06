plugins {
    // Auto-provisions the Java 21 toolchain if the host JDK differs.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "stash"

include("stash-core", "stash-cli", "stash-gui")
