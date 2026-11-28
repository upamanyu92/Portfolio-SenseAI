package com.portfoliosense.ai.domain

import com.portfoliosense.ai.data.Holding

/** Rich-text-lite building blocks for learn cards. `**bold**` spans are rendered by the UI. */
sealed interface LearnBlock {
    data class Paragraph(val text: String) : LearnBlock
    data class Bullets(val items: List<String>) : LearnBlock
    data class Example(val text: String) : LearnBlock
    data class Table(val header: List<String>, val rows: List<List<String>>) : LearnBlock
}

data class LearnTopic(
    val key: String,
    val label: String,
    val icon: String,
    val title: String,
    val summary: String,
    val body: List<LearnBlock>,
)

/** Same content as the Learn page of the web dashboard (app/static/index.html). */
object LearnContent {
    val topics: List<LearnTopic> = listOf(
        LearnTopic(
            key = "sip", label = "SIP Basics", icon = "📈", title = "What is SIP?",
            summary = "Systematic Investment Plan lets you invest fixed amounts at regular intervals, averaging your purchase cost over time.",
            body = listOf(
                LearnBlock.Paragraph("A **Systematic Investment Plan (SIP)** is a disciplined method. Instead of a lump sum, you invest a fixed amount monthly in a mutual fund scheme."),
                LearnBlock.Bullets(listOf(
                    "**Rupee-cost averaging:** Buy more units when prices are low.",
                    "**Compounding:** Returns reinvested, growing corpus over time.",
                    "**Disciplines saving:** Auto-debit ensures consistency.",
                )),
                LearnBlock.Example("₹5,000/month at 12% CAGR for 10 years → ₹11.6 lakh corpus."),
            ),
        ),
        LearnTopic(
            key = "diversification", label = "Diversification", icon = "🧩", title = "Diversification",
            summary = "Spreading investments across asset classes reduces total risk without proportionally reducing returns.",
            body = listOf(
                LearnBlock.Paragraph("**Diversification** allocates investments among various instruments to minimise single-asset exposure."),
                LearnBlock.Bullets(listOf(
                    "**Cross-asset:** Mix equity, debt, gold & REITs.",
                    "**Cross-sector:** Avoid concentration in only IT or PSU.",
                    "**Cross-cap:** Balance large-cap stability with mid/small-cap growth.",
                )),
                LearnBlock.Example("A pure IT portfolio carries 2× the volatility of a diversified one."),
            ),
        ),
        LearnTopic(
            key = "elss", label = "ELSS & Tax Saving", icon = "💰", title = "ELSS & Tax Saving",
            summary = "Equity Linked Saving Schemes offer a Section 80C deduction (old tax regime) with the shortest lock-in of 3 years.",
            body = listOf(
                LearnBlock.Paragraph("**ELSS** funds invest ≥80% in equities and qualify for up to ₹1.5 lakh deduction under Sec 80C."),
                LearnBlock.Bullets(listOf(
                    "**Lock-in:** 3 years — shortest among 80C instruments.",
                    "**Tax regime:** The 80C deduction is available only under the old regime; the default new regime doesn't allow it.",
                    "**Returns:** Market-linked; historically 12–16% CAGR long-term.",
                    "**LTCG:** Gains above ₹1.25 lakh a year are taxed at 12.5% (rules since 23 July 2024).",
                )),
                LearnBlock.Example("On ₹1.5 lakh invested, save up to ₹46,800 tax (30% slab + cess, old regime)."),
            ),
        ),
        LearnTopic(
            key = "pnl", label = "Understanding P&L", icon = "📊", title = "Understanding P&L",
            summary = "Realised vs unrealised P&L, XIRR, and how to interpret your portfolio’s performance metrics.",
            body = listOf(
                LearnBlock.Bullets(listOf(
                    "**Unrealised P&L:** Paper gains/losses on positions you still hold. Fluctuates daily.",
                    "**Realised P&L:** Locked-in gains after you sell. Taxable event.",
                    "**Absolute Return:** (Current − Invested) / Invested × 100",
                    "**XIRR:** Annualised return accounting for cash-flow timing — more accurate for SIPs.",
                    "**Tax on equity gains:** Held ≤12 months: 20% STCG. Held longer: 12.5% LTCG on gains above ₹1.25 lakh a year.",
                )),
                LearnBlock.Example("XIRR of 12% means your money grew at 12% p.a. compounded."),
            ),
        ),
        LearnTopic(
            key = "etf", label = "ETF vs Mutual Fund", icon = "🏛", title = "ETF vs Mutual Fund",
            summary = "Both hold a basket of assets, but ETFs trade live on exchanges while mutual funds are priced at end-of-day NAV.",
            body = listOf(
                LearnBlock.Table(
                    header = listOf("Feature", "ETF", "Mutual Fund"),
                    rows = listOf(
                        listOf("Trading", "Live on exchange", "End-of-day NAV"),
                        listOf("Expense Ratio", "0.05–0.5%", "0.5–2%"),
                        listOf("Min Investment", "1 unit", "₹500 SIP"),
                        listOf("Liquidity", "Intraday", "T+1 to T+3"),
                        listOf("SIP available", "✗", "✓"),
                    ),
                ),
            ),
        ),
        LearnTopic(
            key = "rebalancing", label = "Portfolio Rebalancing", icon = "⚖️", title = "Portfolio Rebalancing",
            summary = "Regularly realigning asset weights to target allocation keeps your risk profile intact as markets move.",
            body = listOf(
                LearnBlock.Bullets(listOf(
                    "**Time-based:** Rebalance quarterly or annually.",
                    "**Threshold-based:** Rebalance when any asset drifts >5% from target.",
                    "**Tax-smart:** Use new inflows first to avoid capital gains triggers.",
                )),
                LearnBlock.Example("Equity grows 60% → 75%? Sell some to restore your 60/40 split."),
            ),
        ),
        LearnTopic(
            key = "harvest", label = "Tax-Loss Harvesting", icon = "✂️", title = "Tax-Loss Harvesting",
            summary = "Booking unrealised losses can offset taxable capital gains — and you can stay invested by re-buying.",
            body = listOf(
                LearnBlock.Bullets(listOf(
                    "**How it works:** Sell a holding trading below cost to realise the loss, then re-invest in it or a similar fund.",
                    "**Set-off rules:** Short-term losses offset short- and long-term gains; long-term losses offset only long-term gains.",
                    "**Carry forward:** Unused capital losses carry forward for up to 8 years if you file your return on time.",
                    "**Gains harvesting:** Booking up to ₹1.25 lakh of long-term equity gains each year resets your cost at no tax.",
                )),
                LearnBlock.Example("Book ₹40,000 of short-term losses against ₹60,000 of STCG → taxable STCG falls to ₹20,000, saving ₹8,000 at 20%."),
                LearnBlock.Paragraph("Check holding periods and consult a tax advisor before acting — this is education, not tax advice."),
            ),
        ),
        LearnTopic(
            key = "psu", label = "PSU Stocks & Funds", icon = "🏗", title = "PSU Stocks & Funds",
            summary = "Public Sector Undertakings offer dividend income and policy-driven growth, backed by government ownership.",
            body = listOf(
                LearnBlock.Bullets(listOf(
                    "**Dividend yield:** PSUs often pay higher dividends due to policy mandates.",
                    "**Policy tailwinds:** Infrastructure thrust can drive strong sector rallies.",
                    "**Risks:** Slower decision-making; subject to potential divestment.",
                    "**Examples:** NTPC, NHPC, NALCO, SBI, BEL, ONGC.",
                )),
            ),
        ),
        LearnTopic(
            key = "gold", label = "Gold as an Asset Class", icon = "🥇", title = "Gold as an Asset Class",
            summary = "Gold ETFs and Sovereign Gold Bonds provide inflation hedge and portfolio insurance with tax advantages.",
            body = listOf(
                LearnBlock.Bullets(listOf(
                    "**Gold ETF:** Backed by physical gold; expense ratio ~0.5%.",
                    "**Gold FoF:** Fund of funds investing into Gold ETFs — allows SIP.",
                    "**SGB:** RBI-issued bonds paying 2.5% a year plus gold price; tax-free if held to maturity. No new tranche since Feb 2024 — existing bonds trade on exchanges.",
                    "**Recommended:** 5–15% of portfolio for hedging inflation and equity volatility.",
                )),
            ),
        ),
    )

    fun topic(key: String): LearnTopic? = topics.firstOrNull { it.key == key }

    private val concentrationPattern = Regex("concentrat|overweight|heavy|sector")
    private val psuPattern = Regex("NTPC|NHPC|ONGC|SBI|BEL|NALCO|PSU")
    private val goldPattern = Regex("GOLD|SGB|GOLDBEES")

    /** Port of `deriveRelevantTopics()` in app.js; returns up to five topic keys in priority order. */
    fun relevantTopics(holdings: List<Holding>, riskFlags: List<String>, sentimentScore: Int): List<String> {
        val topics = linkedSetOf<String>()
        val flags = riskFlags.joinToString(" ").lowercase()
        val hasMf = holdings.any { it.instrumentType == TYPE_MUTUAL_FUND }
        val hasLoss = holdings.any { it.pnl < 0 }

        if (hasMf) topics += listOf("sip", "elss", "etf")
        if (hasLoss || sentimentScore < 50) topics += listOf("pnl", "rebalancing")
        if (hasLoss) topics += "harvest"
        if (concentrationPattern.containsMatchIn(flags)) topics += "diversification"
        if ("rebalanc" in flags) topics += "rebalancing"

        val names = holdings.joinToString(" ") { it.name.uppercase() }
        if (psuPattern.containsMatchIn(names)) topics += "psu"
        if (goldPattern.containsMatchIn(names)) topics += "gold"
        if (holdings.isNotEmpty() && holdings.size < 5) topics += "diversification"
        if (topics.isEmpty()) topics += listOf("diversification", "pnl", "rebalancing")

        return topics.take(5)
    }
}
