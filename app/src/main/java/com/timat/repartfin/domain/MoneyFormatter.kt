package com.timat.repartfin.domain

import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale
import java.math.RoundingMode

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

    /**
     * Parses a user-typed euro amount. Returns null for blank, malformed, negative or
     * absurdly large input (no NaN, no exponent, no Infinity).
     */
    fun parseEuroToCents(input: String): Long? {
        val normalized = input
            .trim()
            .replace(" ", "")
            .replace("\u00A0", "")
            .replace("\u202F", "")
            .replace("€", "")
            .replace(',', '.')
        if (!AmountPattern.matches(normalized)) return null
        val cents = normalized.toBigDecimal().movePointRight(2).setScale(0, RoundingMode.HALF_UP)
        if (cents > MaxCents) return null
        return cents.longValueExact()
    }

    /** Plain amount for pasting in a broker app: "6,37" — no currency, no grouping. */
    fun formatForBroker(cents: Long): String = "%.2f".format(Locale.FRANCE, cents / 100.0)

    fun parseQuantity(input: String): BigDecimal? {
        val normalized = input.trim().replace(" ", "").replace(',', '.')
        if (!AmountPattern.matches(normalized)) return null
        return normalized.toBigDecimal()
    }

    private val AmountPattern = Regex("^\\d{1,12}(\\.\\d{0,6})?$")
    private val MaxCents = BigDecimal(100_000_000_00L)

    /** "60" for 6000 bps, "12,5" for 1250 bps: for editable percentage fields. */
    fun formatBpsInput(bps: Int): String =
        BigDecimal(bps).movePointLeft(2).stripTrailingZeros().toPlainString().replace('.', ',')

    fun formatBps(bps: Int): String = "${"%.2f".format(Locale.FRANCE, bps / 100.0)} %"
}
