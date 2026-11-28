package com.portfoliosense.ai.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

object Format {

    /** ₹ with Indian lakh/crore grouping (e.g. ₹1,23,456.78), max 2 decimals; "–" when missing. */
    fun inr(value: Double?): String {
        if (value == null || !value.isFinite()) return "–"
        val rounded = BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP)
        val sign = if (rounded.signum() < 0) "-" else ""
        val plain = rounded.abs().stripTrailingZeros().toPlainString()
        val intPart = plain.substringBefore('.')
        val fraction = plain.substringAfter('.', "")
        return sign + "₹" + groupIndian(intPart) + if (fraction.isNotEmpty()) ".$fraction" else ""
    }

    /** Compact lakh/crore form for large projections, e.g. ₹11.62 L, ₹1.25 Cr. */
    fun inrCompact(value: Double?): String {
        if (value == null || !value.isFinite()) return "–"
        val sign = if (value < 0) "-" else ""
        val a = kotlin.math.abs(value)
        return when {
            a >= 1e7 -> sign + "₹" + String.format(Locale.ROOT, "%.2f", a / 1e7) + " Cr"
            a >= 1e5 -> sign + "₹" + String.format(Locale.ROOT, "%.2f", a / 1e5) + " L"
            else -> inr(Math.round(value).toDouble())
        }
    }

    private fun groupIndian(digits: String): String {
        if (digits.length <= 3) return digits
        val head = digits.dropLast(3)
        val tail = digits.takeLast(3)
        return head.reversed().chunked(2).joinToString(",").reversed() + "," + tail
    }

    fun quantity(value: Double?): String {
        if (value == null || !value.isFinite()) return "–"
        if (value % 1.0 == 0.0) return value.toLong().toString()
        return String.format(Locale.ROOT, "%.3f", value).trimEnd('0').trimEnd('.')
    }

    fun percent(value: Double?): String {
        if (value == null || !value.isFinite()) return "–"
        val sign = if (value >= 0) "+" else ""
        return sign + String.format(Locale.ROOT, "%.2f", value) + "%"
    }

    fun relativeMinutes(elapsedMillis: Long): String {
        val mins = (elapsedMillis / 60_000L).toInt()
        return when {
            mins <= 0 -> "just now"
            mins == 1 -> "1 min ago"
            else -> "$mins mins ago"
        }
    }

    fun providerLabel(provider: String?): String = when {
        provider.isNullOrBlank() -> "–"
        provider == "fallback" -> "Offline (no AI)"
        else -> provider.replaceFirstChar { it.uppercase() }
    }
}
