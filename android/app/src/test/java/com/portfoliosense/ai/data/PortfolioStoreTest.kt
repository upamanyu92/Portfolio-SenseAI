package com.portfoliosense.ai.data

import com.portfoliosense.ai.domain.ActivityItem
import com.portfoliosense.ai.domain.JobPhase
import com.portfoliosense.ai.domain.PortfolioSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PortfolioStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val sample = PersistedPortfolio(
        lastResult = AnalysisResult(
            provider = "ollama",
            sentimentScore = 61,
            confidenceScore = 77,
            holdings = listOf(Holding("INFY", "stock", 25.0, isin = "INE009A01021", investedValue = 1000.0, currentValue = 1200.0)),
            riskFlags = listOf("IT heavy"),
        ),
        lastAnalyzedAtMillis = 42L,
        activity = listOf(ActivityItem("a1", "demat.xlsx", JobPhase.COMPLETE, "job-1", 40L)),
        snapshots = listOf(PortfolioSnapshot(42L, 1000.0, 1200.0, 61, 1, "ollama")),
    )

    @Test
    fun roundTripsAtomically() {
        val file = File(tmp.root, "nested/portfolio.json")
        val store = JsonFilePortfolioStore(file)
        assertNull(store.load())
        store.save(sample)
        assertEquals(sample, store.load())
        assertFalse(File(file.parentFile, "portfolio.json.tmp").exists())
        store.save(sample.copy(lastAnalyzedAtMillis = 99L))
        assertEquals(99L, store.load()!!.lastAnalyzedAtMillis)
    }

    @Test
    fun unreadableOrFutureDataIsIgnored() {
        val file = tmp.newFile("portfolio.json")
        file.writeText("{not json")
        assertNull(JsonFilePortfolioStore(file).load())
        file.writeText("""{"version":99}""")
        assertNull(JsonFilePortfolioStore(file).load())
        file.writeText("""{"version":1,"unknown_field":true}""")
        assertEquals(PersistedPortfolio(), JsonFilePortfolioStore(file).load())
    }

    @Test
    fun loadsSnapshotsSavedBeforeTheSentimentRename() {
        val file = tmp.newFile("portfolio.json")
        file.writeText(
            """{"version":1,"snapshots":[{"timestampMillis":5,"invested":10.0,"current":12.0,"healthScore":61,"holdings":1,"provider":"cloud"}]}""",
        )
        val loaded = JsonFilePortfolioStore(file).load()!!
        assertEquals(61, loaded.snapshots.single().sentimentScore)
        JsonFilePortfolioStore(file).save(loaded)
        assertTrue(file.readText().contains("\"healthScore\":61"))
    }

    @Test
    fun clearDeletesFile() {
        val file = File(tmp.root, "portfolio.json")
        val store = JsonFilePortfolioStore(file)
        store.save(sample)
        store.clear()
        assertFalse(file.exists())
        assertNull(store.load())
    }
}
