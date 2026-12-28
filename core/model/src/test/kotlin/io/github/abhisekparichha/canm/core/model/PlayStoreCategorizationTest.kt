package io.github.abhisekparichha.canm.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

@Serializable
private data class BenchmarkApp(
    val pkg: String,
    val label: String,
    val expected: String,
    val upi: Boolean = false,
    val sms: Boolean = false,
    val defaultSms: Boolean = false,
    val dial: Boolean = false,
    val defaultDialer: Boolean = false,
    val callScreening: Boolean = false,
    val defaultAlarm: Boolean = false,
    val mailto: Boolean = false,
    val sys: String = "UNDEFINED"
)

class PlayStoreCategorizationTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun loadBenchmark(): List<BenchmarkApp> {
        val raw = javaClass.classLoader!!.getResourceAsStream("play_store_top300.json")!!
            .bufferedReader().use { it.readText() }
        return json.decodeFromString(raw)
    }

    private fun loadProductionCuratedMap(): List<CuratedAppMetadata> {
        val candidates = listOf(
            File("../data/src/main/assets/curated_apps.json"),
            File("core/data/src/main/assets/curated_apps.json")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate core/data/src/main/assets/curated_apps.json from ${File(".").absolutePath}")
        return json.decodeFromString(file.readText())
    }

    private fun BenchmarkApp.toSignals(): AppSignals = AppSignals(
        packageName = pkg,
        label = label,
        handlesUpi = upi,
        handlesSms = sms,
        isDefaultSms = defaultSms,
        handlesDial = dial,
        isDefaultDialer = defaultDialer,
        isCallScreening = callScreening,
        isDefaultAlarm = defaultAlarm,
        handlesMailto = mailto,
        systemCategory = SystemAppCategory.valueOf(sys)
    )

    @Test
    fun `300 top Play Store apps categorize accurately into 7 core categories`() {
        val benchmark = loadBenchmark()
        val curated = loadProductionCuratedMap()
        val classifier = AppClassifier(curated)

        val failures = mutableListOf<String>()
        val perCategory = linkedMapOf<String, Pair<Int, Int>>()

        for (app in benchmark) {
            val result = classifier.classify(app.toSignals())
            val (ok, total) = perCategory[app.expected] ?: (0 to 0)
            val matched = result.categoryId == app.expected
            perCategory[app.expected] = (if (matched) ok + 1 else ok) to (total + 1)
            if (!matched) {
                failures += "[${app.expected}] ${app.label} (${app.pkg}) -> got ${result.categoryId} (${result.source})"
            }
        }

        val passed = benchmark.size - failures.size
        println("=== Play Store 300 Apps -> 7 Core Categories (${curated.size} curated entries) ===")
        perCategory.forEach { (cat, pair) ->
            println("  %-18s : %2d / %2d".format(cat, pair.first, pair.second))
        }
        println("TOTAL: $passed / ${benchmark.size} (${"%.1f".format(passed * 100.0 / benchmark.size)}%)")

        val noCurated = AppClassifier(emptyList())
        val zeroCuratedOk = benchmark.count { noCurated.classify(it.toSignals()).categoryId == it.expected }
        println("UNSEEN (no curated map) accuracy: $zeroCuratedOk / ${benchmark.size} (${"%.1f".format(zeroCuratedOk * 100.0 / benchmark.size)}%)")

        assertEquals(
            "Expected all 300 apps to categorize accurately, but ${failures.size} failed.",
            emptyList<String>(),
            failures
        )
    }

    @Test
    fun `dataset has 300 unique apps mapped into exactly 7 core categories`() {
        val benchmark = loadBenchmark()
        assertEquals(300, benchmark.size)
        assertEquals(300, benchmark.map { it.pkg }.distinct().size)
        assertEquals(DefaultCategories.MAX_CORE_CATEGORIES, benchmark.groupBy { it.expected }.size)
    }
}
