package com.portfoliosense.ai.ui.theme

import androidx.compose.ui.graphics.Color

// ── Violet accent ramp ───────────────────────────────────────────
val Violet100 = Color(0xFFEDE9FE)
val Violet200 = Color(0xFFDDD6FE)
val Violet300 = Color(0xFFC4B5FD)
val Violet400 = Color(0xFFA78BFA)
val Violet500 = Color(0xFF8B5CF6)
val Violet600 = Color(0xFF7C3AED)
val Violet700 = Color(0xFF6D28D9)
val Violet800 = Color(0xFF5B21B6)
val Violet900 = Color(0xFF4C1D95)
val Violet950 = Color(0xFF2E1065)

// ── Dark surfaces (violet-tinted near-black) ─────────────────────
val Ink950 = Color(0xFF0B0814) // background
val Ink900 = Color(0xFF110C1D) // surface
val Ink850 = Color(0xFF161026) // surfaceContainerLow
val Ink800 = Color(0xFF1B1430) // surfaceContainer (cards)
val Ink750 = Color(0xFF22193B) // surfaceContainerHigh
val Ink700 = Color(0xFF2A2047) // surfaceContainerHighest
val Ink600 = Color(0xFF3A2F5C) // outline
val Ink500 = Color(0xFF52467A)

val TextPrimary = Color(0xFFF1EEFB)
val TextSecondary = Color(0xFFB3A9CF)
val TextDim = Color(0xFF7D7399)

// ── Supporting accents ───────────────────────────────────────────
val Cyan400 = Color(0xFF22D3EE)
val Cyan900 = Color(0xFF0E3A4A)
val Fuchsia300 = Color(0xFFF0ABFC)
val Fuchsia900 = Color(0xFF581C5E)

// ── Semantic finance colors ──────────────────────────────────────
val Gain = Color(0xFF34D399)
val GainContainer = Color(0xFF0F3B2E)
val Loss = Color(0xFFF87171)
val LossContainer = Color(0xFF4A1A1F)
val Hold = Color(0xFF60A5FA)
val HoldContainer = Color(0xFF172A4A)
val Warn = Color(0xFFFBBF24)
val WarnContainer = Color(0xFF45340C)

/** Categorical chart palette — violet-led, distinguishable on the dark surfaces. */
val ChartPalette = listOf(
    Violet400,
    Cyan400,
    Violet700,
    Fuchsia300,
    Color(0xFF6366F1), // indigo
    Color(0xFF5B5480), // muted slate-violet for "Others"
)
