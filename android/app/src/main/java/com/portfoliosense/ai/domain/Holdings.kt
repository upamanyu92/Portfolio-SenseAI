package com.portfoliosense.ai.domain

import com.portfoliosense.ai.data.Holding

const val TYPE_STOCK = "stock"
const val TYPE_MUTUAL_FUND = "mutual_fund"

val Holding.invested: Double get() = investedValue ?: 0.0
val Holding.current: Double get() = currentValue ?: 0.0
/** Unrealised P&L, or null when either the invested or the current value is unknown. */
val Holding.pnlOrNull: Double?
    get() = if (investedValue != null && currentValue != null) currentValue - investedValue else null

val Holding.pnl: Double get() = pnlOrNull ?: 0.0

/** P&L % relative to invested value, or null when it can't be computed. */
val Holding.pnlPercent: Double? get() = pnlOrNull?.takeIf { invested > 0 }?.let { it / invested * 100 }

data class PortfolioSummary(
    val invested: Double,
    val current: Double,
    val count: Int,
    val stocks: Int,
    val mutualFunds: Int,
    /** P&L over holdings where both invested and current values are known. */
    val pnl: Double,
    /** Invested value of those same holdings — the base for [pnlPercent]. */
    val pnlBasis: Double,
) {
    val hasPnl: Boolean get() = pnlBasis > 0
    val pnlPercent: Double get() = if (pnlBasis > 0) pnl / pnlBasis * 100 else 0.0

    companion object {
        fun of(holdings: List<Holding>): PortfolioSummary {
            val priced = holdings.filter { it.pnlOrNull != null }
            return PortfolioSummary(
                invested = holdings.sumOf { it.invested },
                current = holdings.sumOf { it.current },
                count = holdings.size,
                stocks = holdings.count { it.instrumentType == TYPE_STOCK },
                mutualFunds = holdings.count { it.instrumentType == TYPE_MUTUAL_FUND },
                pnl = priced.sumOf { it.pnl },
                pnlBasis = priced.sumOf { it.invested },
            )
        }
    }
}

enum class HoldingsFilter(val label: String, val type: String?) {
    ALL("All", null),
    STOCKS("Stocks", TYPE_STOCK),
    MUTUAL_FUNDS("Mutual Funds", TYPE_MUTUAL_FUND),
}

enum class HoldingsSort(val label: String, val comparator: Comparator<Holding>) {
    NAME("Name (A–Z)", compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }),
    CURRENT_VALUE_DESC("Value: High → Low", compareByDescending { it.current }),
    CURRENT_VALUE_ASC("Value: Low → High", compareBy { it.current }),
    PNL_DESC("P&L: High → Low", compareByDescending { it.pnl }),
    PNL_ASC("P&L: Low → High", compareBy { it.pnl }),
    PNL_PCT_DESC("P&L %: High → Low", compareByDescending { it.pnlPercent ?: 0.0 }),
    QUANTITY_DESC("Quantity: High → Low", compareByDescending { it.quantity }),
}

data class HoldingsQuery(
    val filter: HoldingsFilter = HoldingsFilter.ALL,
    val sort: HoldingsSort = HoldingsSort.NAME,
    val search: String = "",
) {
    fun apply(holdings: List<Holding>): List<Holding> {
        val q = search.trim().lowercase()
        return holdings
            .filter { filter.type == null || it.instrumentType == filter.type }
            .filter {
                q.isEmpty() ||
                    it.name.lowercase().contains(q) ||
                    it.isin.orEmpty().lowercase().contains(q) ||
                    it.category.orEmpty().lowercase().contains(q)
            }
            .sortedWith(sort.comparator)
    }
}
