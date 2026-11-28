package com.portfoliosense.ai.domain

/** Illustrative static market data — identical to MARKET_DATA in app/static/app.js. */
object MarketData {
    data class Index(val name: String, val value: String, val change: String, val up: Boolean)
    data class Mover(val name: String, val price: String, val change: String)
    data class Sector(val label: String, val ytdPercent: Double)
    data class Flow(val month: String, val fii: Int, val dii: Int)

    val indices = listOf(
        Index("NIFTY 50", "22,147", "+0.48%", true),
        Index("SENSEX", "73,088", "+0.51%", true),
        Index("NIFTY IT", "35,612", "-1.23%", false),
        Index("NIFTY Bank", "47,204", "+0.83%", true),
        Index("NIFTY Mid", "41,830", "+0.35%", true),
        Index("Gold (MCX)", "₹72,450", "+0.92%", true),
    )

    val sectors = listOf(
        Sector("PSU", 18.4), Sector("Gold", 14.2), Sector("Pharma", 9.7), Sector("Energy", 7.3),
        Sector("Infra", 6.1), Sector("FMCG", -1.2), Sector("Auto", -3.4), Sector("IT", -8.6),
    )

    val gainers = listOf(
        Mover("NATL ALUM", "₹371", "+12.1%"),
        Mover("TATA GOLD", "₹14", "+8.7%"),
        Mover("VODAIDEA", "₹8.9", "+5.5%"),
        Mover("NHPC", "₹77", "+4.2%"),
        Mover("NTPC GREEN", "₹95", "+2.8%"),
    )

    val losers = listOf(
        Mover("SPACENET", "₹3.3", "-87.5%"),
        Mover("SUZLON", "₹41", "-47.5%"),
        Mover("SPRIGHT AGRO", "₹0.47", "-46.6%"),
        Mover("MONOTYPE", "₹0.39", "-30.4%"),
        Mover("LIC INDIA", "₹766", "-15.3%"),
    )

    val flows = listOf(
        Flow("Oct", -3200, 4100), Flow("Nov", -1800, 3200), Flow("Dec", 2100, 1800),
        Flow("Jan", 1600, 2900), Flow("Feb", -2900, 4300), Flow("Mar", 1400, 2700),
    )
}
