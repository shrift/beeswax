package house.rookery.beeswax

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Local-only sweep over an entire live recipe collection (parse invariants +
 * cook-CLI oracle on every file). Gated on the `beeswax.corpusDir` system
 * property (wired from -Pbeeswax.corpusDir or BEESWAX_CORPUS_DIR by Gradle).
 * Skips cleanly when unset so public CI never needs the private collection.
 */
class FullCorpusSweepTest {

    @Test
    fun fullLocalCorpusSweep() {
        val dirPath = System.getProperty("beeswax.corpusDir")?.takeIf { it.isNotBlank() }
        if (dirPath == null) {
            println("SKIPPED: beeswax.corpusDir not set (local-only sweep)")
            return
        }
        val dir = File(dirPath)
        assertTrue(dir.isDirectory, "beeswax.corpusDir is not a directory: $dirPath")
        val files = dir.walkTopDown()
            .onEnter { it.name != ".git" && it.name != ".stfolder" }
            .filter { it.isFile && it.extension == "cook" }
            .sortedBy { it.path }
            .toList()
        assertTrue(files.isNotEmpty(), "no .cook files under $dirPath")

        // Parse + span invariants over every file (never hardcode the count — it grows).
        for (file in files) {
            val text = file.readText()
            val recipe = CooklangParser.parse(text)
            assertTrue(recipe.steps.isNotEmpty(), "${file.name}: no steps parsed")
            for (ing in recipe.ingredients) {
                assertEquals('@', text[ing.span.start], "${file.name}: ingredient span drift")
                assertEquals(ing.name, ing.nameSpan.textIn(text), "${file.name}: nameSpan drift")
            }
        }
        println("full sweep: parsed ${files.size} files with span invariants intact")

        // Oracle across the whole tree (when cook is installed).
        val cook = CookOracle.findCook()
        if (cook == null) {
            println("full sweep: cook CLI absent, oracle portion skipped")
            return
        }
        val summary = CookOracle.compare(cook, files, dir)
        println("full sweep oracle: ${summary.files} files, ${summary.comparedQuantities} quantities compared strictly, ${summary.skippedConvertedUnits} skipped (CLI unit conversion)")
        assertTrue(
            summary.problems.isEmpty(),
            "${summary.problems.size} oracle disagreements:\n" + summary.problems.joinToString("\n"),
        )
    }
}
