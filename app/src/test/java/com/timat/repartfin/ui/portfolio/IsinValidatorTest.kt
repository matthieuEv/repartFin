package com.timat.repartfin.ui.portfolio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IsinValidatorTest {
    @Test
    fun acceptsValidIsins() {
        listOf("FR001400U5Q4", "US5949181045", "DE0007164600", "IE00B4L5Y983", "US0378331005")
            .forEach { isin -> assertTrue(isin, IsinValidator.isValid(isin)) }
    }

    @Test
    fun rejectsInvalidIsins() {
        listOf("US0378331006", "", "US03783310", "us0378331005")
            .forEach { isin -> assertFalse(isin, IsinValidator.isValid(isin)) }
    }
}
