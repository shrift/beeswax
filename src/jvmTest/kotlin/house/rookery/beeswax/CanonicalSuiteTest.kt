package house.rookery.beeswax

import org.yaml.snakeyaml.Yaml
import kotlin.test.Test
import kotlin.test.assertTrue

class CanonicalSuiteTest {

    @Test
    fun canonicalSuitePasses() {
        val yamlText = javaClass.getResourceAsStream("/canonical/canonical.yaml")!!
            .reader().readText()
        @Suppress("UNCHECKED_CAST")
        val root = Yaml().load<Map<String, Any?>>(yamlText)
        @Suppress("UNCHECKED_CAST")
        val tests = root["tests"] as Map<String, Map<String, Any?>>

        val failures = mutableListOf<String>()
        for ((name, tc) in tests) {
            val source = tc["source"] as String
            @Suppress("UNCHECKED_CAST")
            val expected = tc["result"] as Map<String, Any?>
            val problems = compare(expected, CooklangParser.parse(source))
            if (problems.isNotEmpty()) {
                failures += "$name:\n    " + problems.joinToString("\n    ") +
                    "\n    source: " + source.replace("\n", "\\n")
            }
        }
        assertTrue(
            failures.isEmpty(),
            "${failures.size}/${tests.size} canonical tests failed:\n" + failures.joinToString("\n"),
        )
    }

    private fun compare(expected: Map<String, Any?>, recipe: Recipe): List<String> {
        val problems = mutableListOf<String>()

        @Suppress("UNCHECKED_CAST")
        val expSteps = (expected["steps"] as? List<List<Map<String, Any?>>>).orEmpty()
        val actSteps = CanonicalShape.steps(recipe)
        if (expSteps.size != actSteps.size) {
            problems += "step count: expected ${expSteps.size}, got ${actSteps.size} — actual: $actSteps"
        } else {
            for ((si, expItems) in expSteps.withIndex()) {
                val actItems = actSteps[si]
                if (expItems.size != actItems.size) {
                    problems += "step $si items: expected $expItems, got $actItems"
                    continue
                }
                for ((ii, expItem) in expItems.withIndex()) {
                    for ((k, v) in expItem) {
                        if (!valueEquals(v, actItems[ii][k])) {
                            problems += "step $si item $ii '$k': expected '$v', got '${actItems[ii][k]}'"
                        }
                    }
                }
            }
        }

        @Suppress("UNCHECKED_CAST")
        val expMeta = (expected["metadata"] as? Map<String, Any?>).orEmpty()
        val actMeta = CanonicalShape.metadata(recipe)
        if (expMeta.keys.map { it.toString() }.toSet() != actMeta.keys) {
            problems += "metadata keys: expected ${expMeta.keys}, got ${actMeta.keys}"
        } else {
            for ((k, v) in expMeta) {
                if (v.toString() != actMeta[k.toString()]) {
                    problems += "metadata '$k': expected '$v', got '${actMeta[k.toString()]}'"
                }
            }
        }
        return problems
    }

    /** YAML loads 2 as Int and 0.5 as Double; we emit Double — compare numerically. */
    private fun valueEquals(expected: Any?, actual: Any?): Boolean {
        if (expected is Number && actual is Number) return expected.toDouble() == actual.toDouble()
        if (expected is Number || actual is Number) return expected?.toString() == actual?.toString()
        return expected == actual
    }
}
