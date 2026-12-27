package ru.lavafrai.svogame.score.misc

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import kotlin.math.abs

object SvoShopFormatter {
    private val suffixes = arrayOf("", "k", "M", "B", "T", "P")

    const val CURRENCY = "Ƶ"
    fun money(value: Long) = "${formatBalanceAccurate(value)} $CURRENCY"
    fun formatPrice(value: Long): String = "${formatWithSuffix(value)} $CURRENCY"

    fun formatBalanceAccurate(value: Long): String {
        val symbols = DecimalFormatSymbols.getInstance(java.util.Locale.ROOT).apply { groupingSeparator = ' ' }
        return DecimalFormat("#,###", symbols).format(value)
    }

    private fun formatWithSuffix(value: Long): String {
        val sign = if (value < 0) "-" else ""
        val absoluteValue = abs(value)
        if (absoluteValue < 1000L) {
            return "$sign$absoluteValue"
        }

        var suffixIndex = 0
        var decimalValue = BigDecimal(absoluteValue)
        val thousand = BigDecimal(1000)

        while (decimalValue >= thousand && suffixIndex < suffixes.lastIndex) {
            decimalValue = decimalValue.divide(thousand)
            suffixIndex++
        }

        decimalValue = decimalValue.setScale(3, RoundingMode.HALF_UP).stripTrailingZeros()
        if (decimalValue.compareTo(BigDecimal(1000)) >= 0 && suffixIndex < suffixes.lastIndex) {
            decimalValue = decimalValue.divide(thousand).setScale(3, RoundingMode.HALF_UP).stripTrailingZeros()
            suffixIndex++
        }

        return sign + decimalValue.toPlainString() + suffixes[suffixIndex]
    }
}
