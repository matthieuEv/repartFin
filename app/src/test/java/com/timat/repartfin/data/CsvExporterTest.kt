package com.timat.repartfin.data

import com.timat.repartfin.data.local.FinancialProductEntity
import com.timat.repartfin.data.local.MonthlyPlanEntity
import com.timat.repartfin.data.local.MonthlyPurchaseEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class CsvExporterTest {
    @Test
    fun exportContainsProductsPlansPurchasesAndEscapesCsvValues() {
        val csv = CsvExporter.export(
            products = listOf(
                FinancialProductEntity(
                    id = 1,
                    name = "ETF; Monde",
                    accountType = "PEA",
                    isin = "FR001400U5Q4",
                    targetAllocationBps = 6_000,
                    currentQuantity = 2.toBigDecimal(),
                    yahooSymbol = "WPEA.PA",
                    lastPriceCents = 582,
                    lastPriceCurrency = "EUR",
                    lastPriceFetchedAtMillis = 1_778_000_000_000,
                    isActive = true,
                ),
            ),
            plans = listOf(
                MonthlyPlanEntity(
                    month = "2026-05",
                    dcaAmountCents = 30_000,
                    cashRemainingCents = 389,
                    isValidated = true,
                ),
            ),
            purchases = listOf(
                MonthlyPurchaseEntity(
                    id = 10,
                    month = "2026-05",
                    productId = 1,
                    quantity = 31.toBigDecimal(),
                    priceCents = 582,
                    investedAmountCents = 18_042,
                ),
            ),
        )

        val lines = csv.trim().lines()
        assertEquals(4, lines.size)
        assertEquals(
            "section;id;month;productId;name;accountType;isin;targetAllocationBps;currentQuantity;" +
                "yahooSymbol;lastPriceCents;lastPriceCurrency;lastPriceFetchedAtMillis;isActive;" +
                "dcaAmountCents;cashRemainingCents;isValidated;quantity;priceCents;investedAmountCents",
            lines[0],
        )
        assertEquals(
            "product;1;;;\"ETF; Monde\";PEA;FR001400U5Q4;6000;2;WPEA.PA;582;EUR;1778000000000;true;;;;;;",
            lines[1],
        )
        assertEquals(
            "monthly_plan;;2026-05;;;;;;;;;;;;30000;389;true;;;",
            lines[2],
        )
        assertEquals(
            "monthly_purchase;10;2026-05;1;;;;;;;;;;;;;;31;582;18042",
            lines[3],
        )
        assertTrue(csv.endsWith("\n"))
    }
}
