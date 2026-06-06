plugins {
    application
}

dependencies {
    implementation(project(":stash-core"))
    implementation(libs.picocli)
    annotationProcessor(libs.picocli.codegen)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.assertj)
    testRuntimeOnly(libs.junit.platform.launcher)
}

application {
    applicationName = "stash"
    mainClass = "io.github.opieeipo.stash.cli.StashCli"
}

tasks.compileJava {
    // picocli-codegen emits GraalVM native-image config under META-INF/native-image/<project>/
    options.compilerArgs.add("-Aproject=io.github.opieeipo/stash")
}

// Self-contained executable jar: java -jar stash-cli/build/libs/stash-<version>-all.jar
tasks.register<Jar>("fatJar") {
    archiveBaseName = "stash"
    archiveClassifier = "all"
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    manifest {
        attributes["Main-Class"] = application.mainClass.get()
        attributes["Implementation-Title"] = "stash"
        attributes["Implementation-Version"] = project.version
    }
    from(sourceSets.main.get().output)
    dependsOn(configurations.runtimeClasspath)
    from({
        configurations.runtimeClasspath.get()
            .filter { it.name.endsWith(".jar") }
            .map { zipTree(it) }
    }) {
        // Strip per-jar signature files; they are invalid once repacked.
        exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/versions/*/OSGI-INF/**")
    }
}

tasks.named("build") {
    dependsOn("fatJar")
}
