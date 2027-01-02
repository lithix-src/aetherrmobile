import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm") version "2.4.21"
    kotlin("plugin.serialization") version "2.4.21"
    `java-test-fixtures`
}

group = "aetherrf"
version = "0.6.0"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin { compilerOptions { jvmTarget = JvmTarget.JVM_17; allWarningsAsErrors = true } }

dependencies {
    api("com.squareup.okhttp3:okhttp:5.5.1")
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    // Makes certificates for the simulated station.
    testFixturesApi("com.squareup.okhttp3:okhttp-tls:5.5.1")
    testFixturesImplementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    // The station's own test program, built from a fixed commit. Without it, those tests are skipped and say so.
    inputs.property("station", System.getenv("AETHERRF_TEST_STATION") ?: "")
    // One test reads the whole repository: its documents, and what may never be in it.
    inputs.files(fileTree(rootDir.parentFile) { exclude("**/build/**", "**/.gradle/**", "**/.kotlin/**", ".git/**") })
    systemProperty("project", rootDir.parentFile.path)
    testLogging { events("failed", "skipped"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
