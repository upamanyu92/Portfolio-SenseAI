package com.portfoliosense.ai.data

import com.portfoliosense.ai.domain.ActivityItem
import com.portfoliosense.ai.domain.JobPhase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class AnalysisCoordinatorTest {

    private val url = "http://10.0.2.2:8000"
    private val file = StatementFile("demat.xlsx", "application/octet-stream", byteArrayOf(1, 2, 3))
    private val result = AnalysisResult(
        provider = "fallback",
        sentimentScore = 64,
        confidenceScore = 80,
        holdings = listOf(Holding("INFY", "stock", 25.0, investedValue = 1000.0, currentValue = 1250.0)),
    )

    private class Harness(scope: TestScope, val backend: FakeBackend, val store: InMemoryPortfolioStore, maxPolls: Int) {
        val messages = mutableListOf<String>()
        var ids = 0
        val coordinator = AnalysisCoordinator(
            backend = backend,
            store = store,
            scope = scope.backgroundScope,
            ioDispatcher = StandardTestDispatcher(scope.testScheduler),
            clock = { 1_000L },
            newId = { "a${++ids}" },
            maxPollAttempts = maxPolls,
        )

        init {
            scope.backgroundScope.launch(UnconfinedTestDispatcher(scope.testScheduler)) {
                coordinator.messages.collect { messages += it }
            }
        }
    }

    private fun TestScope.harness(
        store: InMemoryPortfolioStore = InMemoryPortfolioStore(),
        maxPolls: Int = 5,
        script: FakeBackend.() -> Unit = {},
    ) = Harness(this, FakeBackend().apply(script), store, maxPolls)

    /** The coordinator lives in backgroundScope, which advanceUntilIdle() skips; move the clock instead. */
    private fun TestScope.settle() {
        advanceTimeBy(10 * 60_000L)
        runCurrent()
    }

    private fun complete() = JobStatusResponse("", "complete", result)

    @Test
    fun uploadPollsUntilCompleteAndPersists() = runTest {
        val h = harness { responses += JobStatusResponse("", "queued"); responses += complete() }
        h.coordinator.restore(url)
        h.coordinator.upload(url, listOf(file))
        runCurrent()
        assertEquals("Analyzing your portfolio…", h.coordinator.progress.value)
        assertEquals(JobPhase.IN_PROGRESS, h.coordinator.data.value.activity.single().phase)

        settle()
        val data = h.coordinator.data.value
        assertEquals(result, data.lastResult)
        assertEquals(1_000L, data.lastAnalyzedAtMillis)
        assertEquals(ActivityItem("a1", "demat.xlsx", JobPhase.COMPLETE, "job-1", 1_000L), data.activity.single())
        assertEquals(1250.0, data.snapshots.single().current, 0.0)
        assertNull(h.coordinator.progress.value)
        assertTrue(h.coordinator.canReanalyze.value)
        assertEquals(data.toPersisted(), h.store.stored)
        assertTrue(h.messages.isEmpty())
    }

    @Test
    fun uploadErrorMarksFailed() = runTest {
        val h = harness { uploadError = ApiException("Queue backend unavailable", 503) }
        h.coordinator.restore(url)
        h.coordinator.upload(url, listOf(file))
        settle()
        assertEquals(JobPhase.FAILED, h.coordinator.data.value.activity.single().phase)
        assertEquals(listOf("Upload failed: Queue backend unavailable"), h.messages)
        assertNull(h.coordinator.data.value.lastResult)
        assertNull(h.coordinator.progress.value)
    }

    @Test
    fun failedAndUnknownJobsStopPolling() = runTest {
        val h = harness {
            responses += JobStatusResponse("", "failed", error = "parse error")
            responses += JobStatusResponse("", "not_found")
        }
        h.coordinator.restore(url)
        h.coordinator.upload(url, listOf(file))
        settle()
        h.coordinator.upload(url, listOf(file))
        settle()
        assertEquals(listOf(JobPhase.FAILED, JobPhase.FAILED), h.coordinator.data.value.activity.map { it.phase })
        assertEquals(listOf("Analysis failed: parse error", "Analysis failed: the job expired or is unknown"), h.messages)
        assertEquals(2, h.backend.pollCalls)
    }

    @Test
    fun timesOutAfterMaxAttempts() = runTest {
        val h = harness(maxPolls = 3)
        h.coordinator.restore(url)
        h.coordinator.upload(url, listOf(file))
        settle()
        assertEquals(3, h.backend.pollCalls)
        assertEquals(JobPhase.FAILED, h.coordinator.data.value.activity.single().phase)
        assertEquals(listOf("Analysis timed out. Please try again."), h.messages)
    }

    @Test
    fun toleratesBriefNetworkErrorsButNotSustainedOnes() = runTest {
        val ok = harness { responses += IOException("blip"); responses += IOException("blip"); responses += complete() }
        ok.coordinator.restore(url)
        ok.coordinator.upload(url, listOf(file))
        settle()
        assertEquals(JobPhase.COMPLETE, ok.coordinator.data.value.activity.single().phase)

        val down = harness { repeat(3) { responses += IOException("offline") } }
        down.coordinator.restore(url)
        down.coordinator.upload(url, listOf(file))
        settle()
        assertEquals(JobPhase.FAILED, down.coordinator.data.value.activity.single().phase)
        assertEquals(listOf("Lost connection while analyzing demat.xlsx."), down.messages)
    }

    @Test
    fun restoreResumesInterruptedJobs() = runTest {
        val saved = PersistedPortfolio(
            activity = listOf(
                ActivityItem("r1", "cams.xlsx", JobPhase.IN_PROGRESS, jobId = "job-9"),
                ActivityItem("r2", "half-uploaded.pdf", JobPhase.QUEUED, jobId = null),
                ActivityItem("r3", "old.pdf", JobPhase.COMPLETE, jobId = "job-1"),
            ),
        )
        val h = harness(store = InMemoryPortfolioStore(saved)) { responses += complete() }
        h.coordinator.restore(url)
        runCurrent()
        assertEquals("Resuming analysis…", h.coordinator.progress.value)
        settle()
        val d = h.coordinator.data.value
        assertEquals(listOf(JobPhase.COMPLETE, JobPhase.FAILED, JobPhase.COMPLETE), d.activity.map { it.phase })
        assertEquals(result, d.lastResult)
        assertEquals(1, d.snapshots.size)
        assertEquals(1, h.backend.pollCalls)
        assertEquals(d.toPersisted(), h.store.stored)
    }

    @Test
    fun reanalyzeNeedsFilesAndReusesThem() = runTest {
        val h = harness { responses += complete(); responses += complete() }
        h.coordinator.restore(url)
        h.coordinator.reanalyze(url)
        settle()
        assertEquals(listOf("Upload at least one portfolio statement first."), h.messages)
        assertFalse(h.coordinator.canReanalyze.value)

        h.coordinator.upload(url, listOf(file))
        settle()
        h.coordinator.reanalyze(url)
        settle()
        assertEquals(2, h.backend.analyzeCalls)
        assertEquals(2, h.coordinator.data.value.snapshots.size)
    }

    @Test
    fun clearForgetsEverything() = runTest {
        val h = harness { responses += complete() }
        h.coordinator.restore(url)
        h.coordinator.upload(url, listOf(file))
        settle()
        h.coordinator.clear()
        settle()
        assertEquals(PortfolioData(), h.coordinator.data.value)
        assertNull(h.store.stored)
        assertFalse(h.coordinator.canReanalyze.value)
    }

    @Test
    fun activityIsCapped() = runTest {
        val h = harness(maxPolls = 1)
        h.coordinator.restore(url)
        repeat(AnalysisCoordinator.MAX_ACTIVITY + 3) { h.coordinator.upload(url, listOf(file)) }
        settle()
        assertEquals(AnalysisCoordinator.MAX_ACTIVITY, h.coordinator.data.value.activity.size)
        assertEquals("a${AnalysisCoordinator.MAX_ACTIVITY + 3}", h.coordinator.data.value.activity.first().id)
    }
}
