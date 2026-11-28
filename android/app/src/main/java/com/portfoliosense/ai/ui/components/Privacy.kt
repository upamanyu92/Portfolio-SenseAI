package com.portfoliosense.ai.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import com.portfoliosense.ai.domain.Format

/** True while "Hide amounts" is on: every rupee value and quantity is masked. */
val LocalHideAmounts = compositionLocalOf { false }

const val MASKED_AMOUNT = "₹ ••••"

@Composable
fun money(value: Double?): String =
    if (LocalHideAmounts.current && value != null) MASKED_AMOUNT else Format.inr(value)

@Composable
fun moneyCompact(value: Double?): String =
    if (LocalHideAmounts.current && value != null) MASKED_AMOUNT else Format.inrCompact(value)

@Composable
fun quantity(value: Double?): String =
    if (LocalHideAmounts.current && value != null) "••" else Format.quantity(value)
