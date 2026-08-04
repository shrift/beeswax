package house.rookery.beeswax

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

class CookCliOracleTest {

    @Test
    fun parserAgreesWithCookCliOnFixtures() {
        val cook = CookOracle.findCook()
        assumeTrue("cook CLI not found on PATH", cook != null)
        val corpusDir = File("src/jvmTest/resources/corpus")
        val files = corpusDir.walkTopDown()
            .filter { it.isFile && it.extension == "cook" }
            .sortedBy { it.path }
            .toList()
        val summary = CookOracle.compare(cook!!, files, corpusDir)
        println("oracle: ${summary.files} files, ${summary.comparedQuantities} quantities compared strictly, ${summary.skippedConvertedUnits} skipped (CLI unit conversion)")
        assertTrue(
            summary.problems.isEmpty(),
            "${summary.problems.size} oracle disagreements:\n" + summary.problems.joinToString("\n"),
        )
    }
}
