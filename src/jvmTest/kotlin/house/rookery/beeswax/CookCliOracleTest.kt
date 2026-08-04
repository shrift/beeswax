package house.rookery.beeswax

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

class CookCliOracleTest {

    @Test
    fun parserAgreesWithCookCliOnFixtures() {
        val cook = CookOracle.findCook()
        if (cook == null) {
            println("SKIPPED: cook CLI not found on PATH")
            return
        }
        val corpusDir = File("src/jvmTest/resources/corpus")
        val files = corpusDir.walkTopDown()
            .filter { it.isFile && it.extension == "cook" }
            .sortedBy { it.path }
            .toList()
        val summary = CookOracle.compare(cook, files, corpusDir)
        println("oracle: ${summary.files} files, ${summary.comparedQuantities} quantities compared strictly, ${summary.skippedConvertedUnits} skipped (CLI unit conversion)")
        assertTrue(
            summary.problems.isEmpty(),
            "${summary.problems.size} oracle disagreements:\n" + summary.problems.joinToString("\n"),
        )
    }
}
