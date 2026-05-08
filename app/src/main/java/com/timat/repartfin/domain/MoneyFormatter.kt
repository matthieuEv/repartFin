package com.timat.repartfin.domain

import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToLong

object MoneyFormatter {
    private val euroFormat = NumberFormat.getCurrencyInstance(Locale.FRANCE)
    private val wholeEuroFormat = NumberFormat.getCurrencyInstance(Locale.FRANCE).apply {
        minimumFractionDigits = 0
        maximumFractionDigits = 0
    }

    fun formatCents(cents: Long): String = euroFormat.format(cents / 100.0)

    fun formatWholeEuros(cents: Long): String = wholeEuroFormat.format(cents / 100.0)

    fun formatPrice(cents: Long, currency: String?): String {
        if (currency == "EUR" || currency.isNullOrBlank()) return formatCents(cents)
        return "${"%.2f".format(Locale.FRANCE, cents / 100.0)} $currency"
    }

    fun formatCentsInput(cents: Long): String = "%.2f".format(Locale.FRANCE, cents / 100.0)

    fun formatQuantity(quantity: BigDecimal): String {
        return quantity.stripTrailingZeros().toPlainString().replace('.', ',')
    }

    fun parseEuroToCents(input: String): Long? {
        val normalized = input
            .trim()
            .replace(" ", "")
            .replace("€", "")
            .replace(',', '.')
        if (normalized.isEmpty()) return 0L
        return normalized.toDoubleOrNull()?.let { (it * 100).roundToLong() }
    }

    fun formatBps(bps: Int): String = "${"%.2f".format(Locale.FRANCE, bps / 100.0)} %"
}
