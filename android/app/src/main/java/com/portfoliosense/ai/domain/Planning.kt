package com.portfoliosense.ai.domain

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow

/**
 * SIP projection using the standard Indian SIP convention: contributions at the start of each
 * month, compounded monthly at (annual return / 12). With no step-up this equals
 * P × ((1+i)^n − 1) / i × (1+i).
 */
object SipCalculator {
    data class YearPoint(val year: Int, val invested: Double, val value: Double)

    data class Projection(val invested: Double, val futureValue: Double, val yearly: List<YearPoint>) {
        val gains: Double get() = futureValue - invested
    }

    fun project(
        monthly: Double,
        annualReturnPct: Double,
        years: Int,
        annualStepUpPct: Double = 0.0,
        lumpSum: Double = 0.0,
    ): Projection {
        val i = annualReturnPct / 100 / 12
        var value = lumpSum
        var invested = lumpSum
        var contribution = monthly
        val points = ArrayList<YearPoint>(years.coerceAtLeast(0))
        for (year in 1..years) {
            repeat(12) {
                value = (value + contribution) * (1 + i)
                invested += contribution
            }
            points += YearPoint(year, invested, value)
            contribution *= 1 + annualStepUpPct / 100
        }
        return Projection(invested, value, points)
    }
}

object GoalPlanner {
    data class Plan(
        val targetToday: Double,
        /** Target in future rupees after inflation. */
        val targetFuture: Double,
        /** Projected value of the corpus you already have. */
        val existingFuture: Double,
        val monthlySip: Double,
        val lumpSumToday: Double,
    ) {
        val alreadyCovered: Boolean get() = monthlySip <= 0.0
    }

    fun plan(
        targetToday: Double,
        years: Int,
        annualReturnPct: Double,
        inflationPct: Double,
        annualStepUpPct: Double = 0.0,
        existingCorpus: Double = 0.0,
    ): Plan {
        val n = years.coerceAtLeast(1)
        val future = targetToday * (1 + inflationPct / 100).pow(n)
        val existingFuture = SipCalculator.project(0.0, annualReturnPct, n, lumpSum = existingCorpus).futureValue
        val gap = max(0.0, future - existingFuture)
        // Projection is linear in the monthly amount, so solve with the value of ₹1/month.
        val perRupee = SipCalculator.project(1.0, annualReturnPct, n, annualStepUpPct).futureValue
        val growth = (1 + annualReturnPct / 100 / 12).pow(12 * n)
        return Plan(
            targetToday = targetToday,
            targetFuture = future,
            existingFuture = existingFuture,
            monthlySip = if (gap > 0 && perRupee > 0) gap / perRupee else 0.0,
            lumpSumToday = gap / growth,
        )
    }
}

object Rebalancer {
    /** Target mix in whole percent; Gold is the remainder so the mix always sums to 100. */
    data class Target(val equity: Int, val debt: Int) {
        init {
            require(equity in 0..100 && debt in 0..100 && equity + debt <= 100) { "Invalid target $equity/$debt" }
        }

        val gold: Int get() = 100 - equity - debt

        fun weightOf(c: AssetClass): Double = when (c) {
            AssetClass.EQUITY -> equity
            AssetClass.DEBT -> debt
            AssetClass.GOLD -> gold
        } / 100.0

        companion object {
            val Default = Target(equity = 70, debt = 20)
        }
    }

    enum class Mode(val label: String) { FULL("Buy & sell"), TOP_UP("Top-up only") }

    data class Line(
        val assetClass: AssetClass,
        val current: Double,
        val currentWeight: Double,
        val targetWeight: Double,
        /** Positive = buy, negative = sell, in rupees. */
        val delta: Double,
    ) {
        val drift: Double get() = currentWeight - targetWeight
    }

    data class Plan(
        val mode: Mode,
        val total: Double,
        val lines: List<Line>,
        /** New money needed (top-up mode only). */
        val freshInvestment: Double,
        val maxDrift: Double,
        val needsRebalance: Boolean,
        /** False when top-up mode can't reach the target (a held class has a 0% target). */
        val feasible: Boolean,
        val blockingClass: AssetClass? = null,
    )

    const val DRIFT_BAND = 0.05

    fun plan(current: Map<AssetClass, Double>, target: Target, mode: Mode, driftBand: Double = DRIFT_BAND): Plan {
        val total = AssetClass.entries.sumOf { current[it] ?: 0.0 }
        if (total <= 0) return Plan(mode, 0.0, emptyList(), 0.0, 0.0, needsRebalance = false, feasible = true)

        val blocking = AssetClass.entries.firstOrNull { (current[it] ?: 0.0) > 0 && target.weightOf(it) == 0.0 }
        val feasible = mode == Mode.FULL || blocking == null
        val newTotal = when {
            mode == Mode.FULL || !feasible -> total
            // Smallest total at which no class is above its target share.
            else -> AssetClass.entries.filter { target.weightOf(it) > 0 }
                .maxOf { (current[it] ?: 0.0) / target.weightOf(it) }
                .coerceAtLeast(total)
        }

        val lines = AssetClass.entries.map {
            val c = current[it] ?: 0.0
            val t = target.weightOf(it)
            Line(it, c, c / total, t, if (feasible) t * newTotal - c else 0.0)
        }
        val maxDrift = lines.maxOf { abs(it.drift) }
        return Plan(
            mode = mode,
            total = total,
            lines = lines,
            freshInvestment = if (mode == Mode.TOP_UP && feasible) newTotal - total else 0.0,
            maxDrift = maxDrift,
            needsRebalance = maxDrift > driftBand,
            feasible = feasible,
            blockingClass = if (feasible) null else blocking,
        )
    }

    fun plan(insights: PortfolioInsights, target: Target, mode: Mode): Plan =
        plan(AssetClass.entries.associateWith { insights.classValue(it) }, target, mode)
}
