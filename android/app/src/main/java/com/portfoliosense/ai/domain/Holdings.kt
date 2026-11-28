package com.portfoliosense.ai.domain

import com.portfoliosense.ai.data.Holding

const val TYPE_STOCK = "stock"
const val TYPE_MUTUAL_FUND = "mutual_fund"

val Holding.invested: Double get() = investedValue ?: 0.0
val Holding.current: Double get() = currentValue ?: 0.0
val Holding.pnl: Double get() = current - invested

/** P&L % relative to invested value, or null when invested value is unknown. */
val Holding.pnlPercent: Double? get() = if (invested > 0) pnl / invested * 100 else null

data class PortfolioSummary(
    val invested: Double,
    val current: Double,
    val count: Int,
    val stocks: Int,
    val mutualFunds: Int,
) {
    val pnl: Double get() = current - invested
    val pnlPercent: Double get() = if (invested > 0) pnl / invested * 100 else 0.0

    companion object {
        fun of(holdings: List<Holding>) = PortfolioSummary(
            invested = holdings.sumOf { it.invested },
            current = holdings.sumOf { it.current },
            count = holdings.size,
            stocks = holdings.count { it.instrumentType == TYPE_STOCK },
            mutualFunds = holdings.count { it.instrumentType == TYPE_MUTUAL_FUND },
        )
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
