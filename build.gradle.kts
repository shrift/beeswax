plugins {
    kotlin("multiplatform") version "2.2.0"
}

group = "house.rookery"
version = "0.1.0-SNAPSHOT"

repositories {
    mavenCentral()
}

kotlin {
    jvmToolchain(17)
    // JVM only for now: the Android app consumes JVM artifacts.
    // The parser is pure commonMain, so more targets are a later build-file flip.
    jvm()

    sourceSets {
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        jvmTest.dependencies {
            implementation("org.yaml:snakeyaml:2.4")
        }
        // jvmTest dependencies are added by the canonical-suite and oracle tasks.
    }
}

tasks.withType<Test>().configureEach {
    testLogging {
        events("failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStandardStreams = true
    }
}
