buildscript {
    repositories { mavenCentral() }
    // Reads the canonical suite for generateCanonicalCases below.
    dependencies { classpath("org.yaml:snakeyaml:2.4") }
}

plugins {
    kotlin("multiplatform") version "2.2.21"
}

group = "house.rookery"
version = "0.1.0-SNAPSHOT"

repositories {
    mavenCentral()
}

// The canonical suite runs on every target, but wasm has no classpath resources and
// SnakeYAML is JVM-only: turn the vendored YAML into Kotlin literals at build time.
val generateCanonicalCases by tasks.registering {
    val yaml = layout.projectDirectory.file("src/commonTest/resources/canonical/canonical.yaml")
    val outDir = layout.buildDirectory.dir("generated/canonical/commonTest/kotlin")
    inputs.file(yaml)
    outputs.dir(outDir)
    doLast {
        fun quoted(s: String): String = buildString {
            append('"')
            for (c in s) when {
                c == '\\' || c == '"' || c == '$' -> append('\\').append(c)
                c < ' ' -> append("\\u").append(c.code.toString(16).padStart(4, '0'))
                else -> append(c)
            }
            append('"')
        }
        fun literal(v: Any?): String = when (v) {
            null -> "null"
            is String -> quoted(v)
            is Int, is Double, is Boolean -> v.toString()
            is List<*> -> v.joinToString(", ", "listOf<Any?>(", ")") { literal(it) }
            is Map<*, *> -> v.entries.joinToString(", ", "mapOf<String, Any?>(", ")") {
                quoted(it.key.toString()) + " to " + literal(it.value)
            }
            else -> error("canonical.yaml: unsupported value type ${v.javaClass.name}")
        }
        val root = yaml.asFile.reader().use { org.yaml.snakeyaml.Yaml().load<Map<String, Any?>>(it) }
        val cases = (root["tests"] as Map<*, *>).entries.toList()
        val source = buildString {
            appendLine("package house.rookery.beeswax")
            appendLine()
            appendLine("internal fun canonicalCases(): Map<String, Map<String, Any?>> = mapOf(")
            cases.forEachIndexed { i, case -> appendLine("    ${quoted(case.key.toString())} to case$i(),") }
            appendLine(")")
            // One function per case keeps each under the JVM's method size limit.
            cases.forEachIndexed { i, case ->
                appendLine()
                appendLine("private fun case$i(): Map<String, Any?> = ${literal(case.value)}")
            }
        }
        outDir.get().file("CanonicalCases.kt").asFile.writeText(source)
    }
}

kotlin {
    jvmToolchain(17)
    // JVM for the Android app and the desktop helper; wasmJs for the web build of the shared screens.
    jvm()
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs {
        browser()
        nodejs()
    }
    explicitApi()

    sourceSets {
        commonTest {
            kotlin.srcDir(generateCanonicalCases)
            dependencies {
                implementation(kotlin("test"))
            }
        }
        jvmTest.dependencies {
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
        }
    }
}

tasks.withType<Test>().configureEach {
    testLogging {
        events("failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStandardStreams = true
    }
}

// Local-only full-corpus sweep: activate with -Pbeeswax.corpusDir=/path/to/recipes
// or the BEESWAX_CORPUS_DIR environment variable. Unset ⇒ the sweep test skips.
tasks.withType<Test>().configureEach {
    val corpusDir = (findProperty("beeswax.corpusDir") as String?) ?: System.getenv("BEESWAX_CORPUS_DIR")
    if (corpusDir != null) systemProperty("beeswax.corpusDir", corpusDir)
}
