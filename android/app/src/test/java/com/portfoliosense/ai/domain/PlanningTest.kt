package com.portfoliosense.ai.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class PlanningTest {

    @Test
    fun sip_matchesStandardFormulaAndLearnExample() {
        // Learn page: ₹5,000/month at 12% for 10 years → ₹11.6 lakh.
        val p = SipCalculator.project(5_000.0, 12.0, 10)
        val i = 0.01
        val formula = 5_000 * ((1 + i).pow(120) - 1) / i * (1 + i)
        assertEquals(formula, p.futureValue, 0.01)
        assertEquals(1_161_695.0, p.futureValue, 1.0)
        assertEquals(600_000.0, p.invested, 0.0)
        assertEquals(10, p.yearly.size)
        assertEquals(p.futureValue, p.yearly.last().value, 0.0)
        assertEquals(p.futureValue - p.invested, p.gains, 0.0)
    }

    @Test
    fun sip_stepUpAndLumpSum() {
        val p = SipCalculator.project(5_000.0, 12.0, 10, annualStepUpPct = 10.0)
        val expectedInvested = (0 until 10).sumOf { 60_000 * 1.1.pow(it) }
        assertEquals(expectedInvested, p.invested, 0.01)
        assertTrue(p.futureValue > SipCalculator.project(5_000.0, 12.0, 10).futureValue)

        val lump = SipCalculator.project(0.0, 12.0, 5, lumpSum = 100_000.0)
        assertEquals(100_000 * 1.01.pow(60), lump.futureValue, 0.01)
        assertEquals(100_000.0, lump.invested, 0.0)
    }

    @Test
    fun goal_requiredSipReachesInflatedTarget() {
        val plan = GoalPlanner.plan(targetToday = 5_000_000.0, years = 15, annualReturnPct = 12.0, inflationPct = 6.0)
        assertEquals(5_000_000 * 1.06.pow(15), plan.targetFuture, 0.01)
        val achieved = SipCalculator.project(plan.monthlySip, 12.0, 15).futureValue
        assertEquals(plan.targetFuture, achieved, 0.5)
        assertEquals(plan.targetFuture, plan.lumpSumToday * 1.01.pow(180), 0.5)
        assertFalse(plan.alreadyCovered)
    }

    @Test
    fun goal_countsExistingCorpusAndStepUp() {
        val base = GoalPlanner.plan(1_000_000.0, 10, 12.0, 6.0)
        val withCorpus = GoalPlanner.plan(1_000_000.0, 10, 12.0, 6.0, existingCorpus = 200_000.0)
        val withStepUp = GoalPlanner.plan(1_000_000.0, 10, 12.0, 6.0, annualStepUpPct = 10.0)
        assertTrue(withCorpus.monthlySip < base.monthlySip)
        assertTrue(withStepUp.monthlySip < base.monthlySip)
        val covered = GoalPlanner.plan(1_000_000.0, 10, 12.0, 6.0, existingCorpus = 1_000_000.0)
        assertTrue(covered.alreadyCovered)
        assertEquals(0.0, covered.lumpSumToday, 0.0)
    }

    private val overweightEquity = mapOf(AssetClass.EQUITY to 80.0, AssetClass.DEBT to 20.0, AssetClass.GOLD to 0.0)

    @Test
    fun rebalance_fullMode() {
        val p = Rebalancer.plan(overweightEquity, Rebalancer.Target(60, 30), Rebalancer.Mode.FULL)
        assertEquals(listOf(-20.0, 10.0, 10.0), p.lines.map { it.delta }.map { Math.round(it * 1e6) / 1e6 })
        assertEquals(0.2, p.maxDrift, 1e-9)
        assertTrue(p.needsRebalance)
        assertEquals(0.0, p.freshInvestment, 0.0)
        assertEquals(0.0, p.lines.sumOf { it.delta }, 1e-9)
    }

    @Test
    fun rebalance_topUpOnlyNeedsNoSelling() {
        val p = Rebalancer.plan(overweightEquity, Rebalancer.Target(60, 30), Rebalancer.Mode.TOP_UP)
        assertTrue(p.feasible)
        assertEquals(100.0 / 3, p.freshInvestment, 1e-9) // 80 / 0.6 − 100
        assertTrue(p.lines.all { it.delta >= -1e-9 })
        assertEquals(0.0, p.lines[0].delta, 1e-9)
        assertEquals(p.freshInvestment, p.lines.sumOf { it.delta }, 1e-9)
    }

    @Test
    fun rebalance_topUpInfeasibleWhenHeldClassTargetIsZero() {
        val p = Rebalancer.plan(
            mapOf(AssetClass.EQUITY to 50.0, AssetClass.GOLD to 50.0),
            Rebalancer.Target(80, 20), // gold target 0%
            Rebalancer.Mode.TOP_UP,
        )
        assertFalse(p.feasible)
        assertEquals(AssetClass.GOLD, p.blockingClass)
    }

    @Test
    fun rebalance_withinBandAndEmpty() {
        val p = Rebalancer.plan(mapOf(AssetClass.EQUITY to 72.0, AssetClass.DEBT to 18.0, AssetClass.GOLD to 10.0), Rebalancer.Target(70, 20), Rebalancer.Mode.FULL)
        assertFalse(p.needsRebalance)
        val empty = Rebalancer.plan(emptyMap(), Rebalancer.Target.Default, Rebalancer.Mode.FULL)
        assertTrue(empty.lines.isEmpty())
        assertNull(empty.blockingClass)
        assertEquals(10, Rebalancer.Target.Default.gold)
        assertThrows(IllegalArgumentException::class.java) { Rebalancer.Target(80, 30) }
    }
}
