package com.portfoliosense.ai.domain

import com.portfoliosense.ai.data.Holding
import kotlin.math.floor
import kotlin.math.roundToInt

enum class AssetClass(val label: String) {
    EQUITY("Equity"),
    DEBT("Debt"),
    GOLD("Gold"),
}

/**
 * Classifies a holding from its name + category. Hybrid funds count as equity except
 * conservative hybrids (mostly debt). Heuristic by design: the backend doesn't return asset classes.
 */
object AssetClassifier {
    private val gold = Regex("\\bGOLD\\b|GOLDBEES|\\bSGB\\b|SOVEREIGN GOLD")
    private val debt = Regex(
        "\\bDEBT\\b|\\bLIQUID\\b|\\bGILT\\b|\\bBONDS?\\b|CORPORATE BOND|BANKING (AND|&) PSU|MONEY MARKET|" +
            "\\bOVERNIGHT\\b|\\bDURATION\\b|CREDIT RISK|FIXED MATURITY|\\bFMP\\b|\\bTREASURY\\b|T-BILL|FLOATER|" +
            "CONSERVATIVE HYBRID|\\bINCOME FUND\\b",
    )

    fun classify(h: Holding): AssetClass {
        val text = "${h.name} ${h.category.orEmpty()}".uppercase()
        return when {
            gold.containsMatchIn(text) -> AssetClass.GOLD
            debt.containsMatchIn(text) -> AssetClass.DEBT
            else -> AssetClass.EQUITY
        }
    }
}

/** Value used for weighting: current value when known, else invested value. */
val Holding.marketValue: Double
    get() = currentValue?.takeIf { it > 0 } ?: investedValue?.takeIf { it > 0 } ?: 0.0

data class AllocationEntry(val label: String, val value: Double, val weight: Double)

data class InsightAlert(val severity: Severity, val title: String, val detail: String)

/** Splits 100 across [values] proportionally with the largest-remainder method (always sums to 100). */
fun percentages(values: List<Double>): List<Int> {
    val total = values.sum()
    if (total <= 0) return values.map { 0 }
    val raw = values.map { it / total * 100 }
    val result = raw.map { floor(it).toInt() }.toMutableList()
    var remainder = 100 - result.sum()
    for (i in raw.indices.sortedByDescending { raw[it] - floor(raw[it]) }) {
        if (remainder <= 0) break
        result[i]++
        remainder--
    }
    return result
}

/** Top [maxSlices]-1 entries plus "Others", as integer percentages summing to 100. */
fun List<AllocationEntry>.toSlices(maxSlices: Int = 5, othersLabel: String = "Others"): List<Slice> {
    val positive = filter { it.value > 0 }.sortedByDescending { it.value }
    if (positive.isEmpty()) return emptyList()
    val shown = if (positive.size <= maxSlices) positive else positive.take(maxSlices - 1)
    val labels = shown.map { it.label }.toMutableList()
    val values = shown.map { it.value }.toMutableList()
    if (positive.size > shown.size) {
        labels += othersLabel
        values += positive.drop(shown.size).sumOf { it.value }
    }
    return labels.zip(percentages(values)) { l, p -> Slice(l, p) }
}

data class PortfolioInsights(
    val totalValue: Double,
    /** Every holding, largest first. */
    val byHolding: List<AllocationEntry>,
    val byAssetClass: List<AllocationEntry>,
    val byType: List<AllocationEntry>,
    val byCategory: List<AllocationEntry>,
    val topHoldingWeight: Double,
    val top3Weight: Double,
    /** 1 / Σw² — how many equally weighted holdings this portfolio behaves like. */
    val effectiveHoldings: Double,
    val diversificationScore: Int,
    val winners: List<Holding>,
    val laggards: List<Holding>,
    val harvestCandidates: List<Holding>,
    val harvestableLoss: Double,
    val alerts: List<InsightAlert>,
) {
    val hasValues: Boolean get() = totalValue > 0

    fun weightOf(h: Holding): Double = if (totalValue > 0) h.marketValue / totalValue else 0.0

    fun classValue(assetClass: AssetClass): Double =
        byAssetClass.firstOrNull { it.label == assetClass.label }?.value ?: 0.0

    companion object {
        const val SINGLE_POSITION_LIMIT = 0.25
        const val TOP3_LIMIT = 0.60
        const val CATEGORY_LIMIT = 0.40
        const val GOLD_LIMIT = 0.20
        const val DEEP_LOSS_PCT = -20.0
        const val MIN_HOLDINGS = 5
        /** Effective holdings at which the diversification score reaches 100. */
        const val FULLY_DIVERSIFIED = 10.0

        val Empty = of(emptyList())

        fun of(holdings: List<Holding>): PortfolioInsights {
            val total = holdings.sumOf { it.marketValue }
            fun entries(groups: Map<String, Double>) = groups
                .map { (k, v) -> AllocationEntry(k, v, if (total > 0) v / total else 0.0) }
                .filter { it.value > 0 }
                .sortedByDescending { it.value }

            val byHolding = entries(
                holdings.groupBy { it.name.ifBlank { "Unnamed" } }.mapValues { (_, hs) -> hs.sumOf { it.marketValue } },
            )
            val byClass = entries(
                holdings.groupBy { AssetClassifier.classify(it).label }.mapValues { (_, hs) -> hs.sumOf { it.marketValue } },
            )
            val byType = entries(
                holdings.groupBy {
                    when (it.instrumentType) {
                        TYPE_STOCK -> "Stocks"
                        TYPE_MUTUAL_FUND -> "Mutual Funds"
                        else -> it.instrumentType.replaceFirstChar { c -> c.uppercase() }
                    }
                }.mapValues { (_, hs) -> hs.sumOf { it.marketValue } },
            )
            val byCategory = entries(
                holdings.filter { !it.category.isNullOrBlank() }
                    .groupBy { it.category!!.trim() }
                    .mapValues { (_, hs) -> hs.sumOf { it.marketValue } },
            )

            val weights = byHolding.map { it.weight }
            val hhi = weights.sumOf { it * it }
            val effective = if (hhi > 0) 1 / hhi else 0.0
            val score = if (effective <= 0) 0 else (((effective - 1) / (FULLY_DIVERSIFIED - 1)).coerceIn(0.0, 1.0) * 100).roundToInt()

            val withPct = holdings.filter { it.pnlPercent != null }
            val winners = withPct.filter { it.pnlPercent!! > 0 }.sortedByDescending { it.pnlPercent }.take(3)
            val laggards = withPct.filter { it.pnlPercent!! < 0 }.sortedBy { it.pnlPercent }.take(3)
            val harvest = holdings.filter { it.invested > 0 && it.currentValue != null && it.pnl < 0 }.sortedBy { it.pnl }

            val partial = PortfolioInsights(
                totalValue = total,
                byHolding = byHolding,
                byAssetClass = byClass,
                byType = byType,
                byCategory = byCategory,
                topHoldingWeight = weights.firstOrNull() ?: 0.0,
                top3Weight = weights.take(3).sum(),
                effectiveHoldings = effective,
                diversificationScore = score,
                winners = winners,
                laggards = laggards,
                harvestCandidates = harvest,
                harvestableLoss = harvest.sumOf { -it.pnl },
                alerts = emptyList(),
            )
            return partial.copy(alerts = alertsFor(partial, holdings))
        }

        private fun pct(w: Double) = "${(w * 100).roundToInt()}%"

        private fun alertsFor(i: PortfolioInsights, holdings: List<Holding>): List<InsightAlert> {
            if (!i.hasValues) return emptyList()
            val alerts = mutableListOf<InsightAlert>()
            val top = i.byHolding.first()
            if (top.weight > SINGLE_POSITION_LIMIT) {
                alerts += InsightAlert(
                    Severity.HIGH,
                    "${top.label} is ${pct(top.weight)} of your portfolio",
                    "A single position above 25% ties your returns closely to one company or fund.",
                )
            } else if (i.byHolding.size > 3 && i.top3Weight > TOP3_LIMIT) {
                alerts += InsightAlert(
                    Severity.MEDIUM,
                    "Top 3 holdings are ${pct(i.top3Weight)} of your portfolio",
                    "Spreading new investments across more positions lowers concentration risk.",
                )
            }
            if (i.byHolding.size in 1 until MIN_HOLDINGS) {
                alerts += InsightAlert(
                    Severity.MEDIUM,
                    "Only ${i.byHolding.size} holding${if (i.byHolding.size == 1) "" else "s"}",
                    "A diversified fund or a few more positions would reduce single-name risk.",
                )
            }
            i.byCategory.firstOrNull()?.takeIf { it.weight > CATEGORY_LIMIT && i.byCategory.size > 1 }?.let {
                alerts += InsightAlert(
                    Severity.MEDIUM,
                    "${it.label} is ${pct(it.weight)} of your portfolio",
                    "Sector or category concentration amplifies drawdowns when that segment falls.",
                )
            }
            val deepLosers = holdings.filter { (it.pnlPercent ?: 0.0) <= DEEP_LOSS_PCT }
            if (deepLosers.isNotEmpty()) {
                alerts += InsightAlert(
                    Severity.MEDIUM,
                    "${deepLosers.size} holding${if (deepLosers.size == 1) " is" else "s are"} down 20% or more",
                    deepLosers.joinToString(limit = 3) { it.name } + " — review the thesis or consider tax-loss harvesting.",
                )
            }
            val gold = i.classValue(AssetClass.GOLD) / i.totalValue
            if (gold > GOLD_LIMIT) {
                alerts += InsightAlert(
                    Severity.MEDIUM,
                    "Gold is ${pct(gold)} of your portfolio",
                    "Gold is usually a 5–15% hedge; a larger share can drag long-term returns.",
                )
            } else if (gold == 0.0) {
                alerts += InsightAlert(
                    Severity.LOW,
                    "No gold allocation",
                    "Many investors hold 5–15% in gold ETFs or gold funds as an inflation and crisis hedge.",
                )
            }
            if (i.classValue(AssetClass.DEBT) == 0.0) {
                alerts += InsightAlert(
                    Severity.LOW,
                    "No debt allocation",
                    "Debt funds can cushion equity drawdowns and fund near-term goals.",
                )
            }
            return alerts.sortedBy { it.severity.ordinal }
        }
    }
}
