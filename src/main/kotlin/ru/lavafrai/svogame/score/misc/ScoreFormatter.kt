package ru.lavafrai.svogame.score.misc

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import kotlin.math.abs

object ScoreFormatter {
    private val suffixes = arrayOf("", "k", "M", "B", "T", "P")

    fun formatPrice(value: Long): String = formatWithSuffix(value)

    fun formatBalance(value: Long): String = formatWithSuffix(value)

    fun formatBalanceAccurate(value: Long): String {
        val symbols = DecimalFormatSymbols.getInstance().apply { groupingSeparator = '\'' }
        val fmt = DecimalFormat("#,###", symbols)
        return fmt.format(value)
    }

    private fun formatWithSuffix(value: Long): String {
        val sign = if (value < 0) "-" else ""
        var absVal = abs(value)
        if (absVal < 1000L) return "$sign$absVal"

        var idx = 0
        var d = BigDecimal(absVal)
        val thousand = BigDecimal(1000)

        while (d >= thousand && idx < suffixes.lastIndex) {
            d = d.divide(thousand)
            idx++
        }

        // округляем до максимум 3 знаков после запятой, HALF_UP
        d = d.setScale(3, RoundingMode.HALF_UP).stripTrailingZeros()

        // случай, когда округление привело к 1000 (например 999.9996 -> 1000.000 -> 1000)
        if (d.compareTo(BigDecimal(1000)) >= 0 && idx < suffixes.lastIndex) {
            d = d.divide(thousand) // станет 1
            idx++
            d = d.setScale(3, RoundingMode.HALF_UP).stripTrailingZeros()
        }

        // toPlainString — без экспоненциальной нотации, уже без лишних нулей
        return sign + d.toPlainString() + suffixes[idx]
    }
}
