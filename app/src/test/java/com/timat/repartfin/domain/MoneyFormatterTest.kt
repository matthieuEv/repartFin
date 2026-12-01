package com.timat.repartfin.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class MoneyFormatterTest {
    @Test
    fun parseAcceptsWholeEuroAmounts() {
        assertEquals(50_000L, MoneyFormatter.parseEuroToCents("500"))
    }

    @Test
    fun parseAcceptsCommaDecimalSeparator() {
        assertEquals(50_050L, MoneyFormatter.parseEuroToCents("500,5"))
        assertEquals(637L, MoneyFormatter.parseEuroToCents("6,37"))
    }

    @Test
    fun parseAcceptsGroupingSpaces() {
        assertEquals(123_456L, MoneyFormatter.parseEuroToCents("1 234,56"))
    }

    @Test
    fun parseAcceptsEuroSignWithSpace() {
        assertEquals(637L, MoneyFormatter.parseEuroToCents("6,37 €"))
    }

    @Test
    fun parseAcceptsNarrowNoBreakSpaceUsedByFormatCents() {
        assertEquals(637L, MoneyFormatter.parseEuroToCents("6,37 €"))
        assertEquals(123_456L, MoneyFormatter.parseEuroToCents("1 234,56 €"))
        assertEquals(637L, MoneyFormatter.parseEuroToCents(MoneyFormatter.formatCents(637)))
    }

    @Test
    fun parseRejectsBlankInput() {
        assertNull(MoneyFormatter.parseEuroToCents(""))
        assertNull(MoneyFormatter.parseEuroToCents("   "))
    }

    @Test
    fun parseRejectsNaNExponentInfinityNegativeAndText() {
        assertNull(MoneyFormatter.parseEuroToCents("NaN"))
        assertNull(MoneyFormatter.parseEuroToCents("1e9"))
        assertNull(MoneyFormatter.parseEuroToCents("Infinity"))
        assertNull(MoneyFormatter.parseEuroToCents("-5"))
        assertNull(MoneyFormatter.parseEuroToCents("abc"))
    }

    @Test
    fun formatForBrokerUsesPlainCommaAmount() {
        assertEquals("6,37", MoneyFormatter.formatForBroker(637))
    }

    @Test
    fun formatBpsInputDropsUselessDecimals() {
        assertEquals("60", MoneyFormatter.formatBpsInput(6_000))
        assertEquals("12,5", MoneyFormatter.formatBpsInput(1_250))
    }

    @Test
    fun parseQuantityAcceptsIntegerAndDecimalQuantities() {
        assertEquals(BigDecimal("3"), MoneyFormatter.parseQuantity("3"))
        assertEquals(BigDecimal("2.5"), MoneyFormatter.parseQuantity("2,5"))
    }

    @Test
    fun parseQuantityRejectsNegativeAndText() {
        assertNull(MoneyFormatter.parseQuantity("-1"))
        assertNull(MoneyFormatter.parseQuantity("abc"))
    }
}
