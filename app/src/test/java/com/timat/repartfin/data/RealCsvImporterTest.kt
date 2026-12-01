package com.timat.repartfin.data

import com.timat.repartfin.data.local.FinancialProductEntity
import com.timat.repartfin.domain.AllocationCalculationResult
import com.timat.repartfin.domain.AllocationCalculator
import com.timat.repartfin.domain.ValidatedPurchase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class RealCsvImporterTest {
    @Test
    fun previewImportsOnlyMatchingBuyRowsForDisplayedMonthAndAggregatesThem() {
        val csv = """
            "datetime","date","account_type","category","type","asset_class","name","symbol","shares","price","amount","fee","tax","currency","original_amount","original_currency","fx_rate","description","transaction_id","counterparty_name","counterparty_iban","payment_reference","mcc_code"
            "2026-04-02T08:43:24.776Z","2026-04-02","PEA","TRADING","BUY","FUND","MSCI World Swap PEA EUR (Acc)","IE0002XZSHO1","28.0000000000","6.0060000000","-168.17","","","EUR","","","","Savings plan execution IE0002XZSHO1, quantity: 28","buy-1","","","",""
            "2026-04-02T09:43:24.776Z","2026-04-02","PEA","TRADING","BUY","FUND","MSCI World Swap PEA EUR (Acc)","IE0002XZSHO1","2.0000000000","6.0000000000","-12.00","","","EUR","","","","Savings plan execution IE0002XZSHO1, quantity: 2","buy-2","","","",""
            "2026-04-02T12:51:37.003676Z","2026-04-02","PEA","CASH","TRANSFER_IN","","","","","","168.170000","","","EUR","","","","Versement PEA","cash-1","","","",""
            "2026-04-02T14:02:39.605Z","2026-04-02","DEFAULT","TRADING","BUY","STOCK","Alphabet (A)","US02079K3059","0.1772700000","253.8500000000","-45.00","","","EUR","","","","Savings plan execution US02079K3059, quantity: 0.177270","buy-3","","","",""
            "2026-05-02T14:02:39.605Z","2026-05-02","DEFAULT","TRADING","BUY","STOCK","Alphabet (A)","US02079K3059","0.1000000000","250.0000000000","-25.00","","","EUR","","","","Wrong month","buy-4","","","",""
            "2026-04-02T14:59:10.900Z","2026-04-02","DEFAULT","TRADING","BUY","STOCK","Apple","US0378331005","0.2057610000","218.7000000000","-45.00","","","EUR","","","","Unknown product","buy-5","","","",""
        """.trimIndent()

        val preview = RealCsvImporter.preview(
            csv = csv,
            month = "2026-04",
            products = listOf(
                product(id = 1, isin = "IE0002XZSHO1", accountType = "PEA", name = "World PEA"),
                product(id = 2, isin = "US02079K3059", accountType = "CTO", name = "Alphabet"),
            ),
        )

        assertEquals(3, preview.importedCount)
        assertEquals(2, preview.purchases.size)
        assertEquals(3, preview.ignoredCount)
        val pea = preview.purchases.first { it.productId == 1L }
        val cto = preview.purchases.first { it.productId == 2L }
        assertEquals(BigDecimal("30.0000000000"), pea.quantity)
        assertEquals(18_017L, pea.investedAmountCents)
        assertEquals(601L, pea.priceCents)
        assertEquals(BigDecimal("0.1772700000"), cto.quantity)
        assertEquals(4_500L, cto.investedAmountCents)
    }

    @Test
    fun previewWithNoMatchingRowsImportsNothingAndReportsEveryRowIgnored() {
        val csv = """
            "date","account_type","category","type","symbol","shares","amount","currency"
            "2026-04-02","PEA","TRADING","BUY","UNKNOWN_PEA","28.0000000000","-168.17","EUR"
            "2026-04-02","DEFAULT","TRADING","BUY","UNKNOWN_CTO","0.1772700000","-45.00","EUR"
            "2026-04-02","PEA","CASH","TRANSFER_IN","","","","EUR"
        """.trimIndent()

        val preview = RealCsvImporter.preview(
            csv = csv,
            month = "2026-04",
            products = listOf(
                product(id = 1, isin = "IE0002XZSHO1", accountType = "PEA", name = "World PEA"),
                product(id = 2, isin = "US02079K3059", accountType = "CTO", name = "Alphabet"),
            ),
        )

        assertEquals(0, preview.importedCount)
        assertEquals(0, preview.purchases.size)
        assertEquals(3, preview.ignoredCount)
    }

    @Test
    fun previewReportsOtherMonthsWithCompatibleBuyRows() {
        val csv = """
            "date","account_type","category","type","symbol","shares","amount","currency"
            "2026-05-02","PEA","TRADING","BUY","IE0002XZSHO1","26.0000000000","-168.22","EUR"
            "2026-04-02","PEA","TRADING","BUY","IE0002XZSHO1","28.0000000000","-168.17","EUR"
            "2026-06-01","PEA","CASH","TRANSFER_IN","","","","EUR"
            "2026-05-03","PEA","TRADING","BUY","UNKNOWN","1.0000000000","-10.00","EUR"
        """.trimIndent()

        val preview = RealCsvImporter.preview(
            csv = csv,
            month = "2026-06",
            products = listOf(
                product(id = 1, isin = "IE0002XZSHO1", accountType = "PEA", name = "World PEA"),
            ),
        )

        assertEquals(0, preview.importedCount)
        assertEquals(listOf("2026-05", "2026-04"), preview.importableMonths)
        assertEquals(4, preview.ignoredCount)
    }

    @Test
    fun previewWithAllMatchingRowsImportsEverythingAndIgnoresNothing() {
        val csv = """
            "date","account_type","category","type","symbol","shares","amount","currency"
            "2026-04-02","PEA","TRADING","BUY","IE0002XZSHO1","28.0000000000","-168.17","EUR"
            "2026-04-02","DEFAULT","TRADING","BUY","US02079K3059","0.1772700000","-45.00","EUR"
        """.trimIndent()

        val preview = RealCsvImporter.preview(
            csv = csv,
            month = "2026-04",
            products = listOf(
                product(id = 1, isin = "IE0002XZSHO1", accountType = "PEA", name = "World PEA"),
                product(id = 2, isin = "US02079K3059", accountType = "CTO", name = "Alphabet"),
            ),
        )

        assertEquals(2, preview.importedCount)
        assertEquals(2, preview.purchases.size)
        assertEquals(0, preview.ignoredCount)
        assertEquals(BigDecimal("28.0000000000"), preview.purchases.first { it.productId == 1L }.quantity)
        assertEquals(BigDecimal("0.1772700000"), preview.purchases.first { it.productId == 2L }.quantity)
    }

    @Test
    fun previewAggregatesWholeCsvHoldingsForTrackedProducts() {
        val csv = """
            "date","account_type","category","type","symbol","shares","amount","currency"
            "2026-01-02","PEA","TRADING","BUY","IE0002XZSHO1","28.0000000000","-168.17","EUR"
            "2026-02-02","PEA","TRADING","SELL","IE0002XZSHO1","-3.0000000000","18.00","EUR"
            "2026-02-02","PEA","CASH","DIVIDEND","IE0002XZSHO1","25.0000000000","1.00","EUR"
            "2026-02-02","DEFAULT","TRADING","BUY","US02079K3059","0.1772700000","-45.00","EUR"
        """.trimIndent()

        val preview = RealCsvImporter.preview(
            csv = csv,
            month = "2026-02",
            products = listOf(
                product(id = 1, isin = "IE0002XZSHO1", accountType = "PEA", name = "World PEA"),
                product(id = 2, isin = "US02079K3059", accountType = "CTO", name = "Alphabet"),
            ),
        )

        assertEquals(BigDecimal("25.0000000000"), preview.holdings.first { it.productId == 1L }.quantity)
        assertEquals(BigDecimal("0.1772700000"), preview.holdings.first { it.productId == 2L }.quantity)
    }

    @Test
    fun previewResetsTrackedProductsMissingFromRecognizedHoldingsToZero() {
        val csv = """
            "date","account_type","category","type","symbol","shares","amount","currency"
            "2026-01-02","PEA","TRADING","BUY","IE0002XZSHO1","28.0000000000","-168.17","EUR"
        """.trimIndent()

        val preview = RealCsvImporter.preview(
            csv = csv,
            month = "2026-01",
            products = listOf(
                product(id = 1, isin = "IE0002XZSHO1", accountType = "PEA", name = "World PEA"),
                product(id = 2, isin = "US02079K3059", accountType = "CTO", name = "Alphabet"),
            ),
        )

        assertEquals(2, preview.holdings.size)
        assertEquals(BigDecimal("28.0000000000"), preview.holdings.first { it.productId == 1L }.quantity)
        assertEquals(BigDecimal.ZERO, preview.holdings.first { it.productId == 2L }.quantity)
    }

    @Test
    fun importedCsvShowsAllocationDriftAfterSixTwelveAndTwentyFourMonthsOfHistory() {
        listOf(6, 12, 24).forEach { monthsOfHistory ->
            val products = listOf(
                product(id = 1, isin = "IE0002XZSHO1", accountType = "PEA", name = "World PEA", targetBps = 6_000),
                product(id = 2, isin = "US02079K3059", accountType = "CTO", name = "Alphabet", targetBps = 4_000),
            )
            val historicalPurchases = buildList {
                repeat(monthsOfHistory) {
                    add(ValidatedPurchase(productId = 1, quantity = BigDecimal("10")))
                    add(ValidatedPurchase(productId = 2, quantity = BigDecimal("8")))
                }
            }
            val plannedBaseline = AllocationCalculator().calculate(
                products = products.mapNotNull { it.toAllocationProduct() },
                validatedPurchases = historicalPurchases,
                monthlyDcaCents = 0,
            ) as AllocationCalculationResult.Success

            val preview = RealCsvImporter.preview(
                csv = """
                    "date","account_type","category","type","symbol","shares","amount","currency"
                    "2026-04-02","PEA","TRADING","BUY","IE0002XZSHO1","120.0000000000","-720.00","EUR"
                    "2026-04-02","DEFAULT","TRADING","BUY","US02079K3059","1.0000000000","-10.00","EUR"
                """.trimIndent(),
                month = "2026-04",
                products = products,
            )
            val actualPurchases = historicalPurchases + preview.toMonthlyPurchases().map {
                ValidatedPurchase(productId = it.productId, quantity = it.quantity)
            }

            val afterImport = AllocationCalculator().calculate(
                products = products.mapNotNull { it.toAllocationProduct() },
                validatedPurchases = actualPurchases,
                monthlyDcaCents = 0,
            ) as AllocationCalculationResult.Success

            val baselineWorldDrift = plannedBaseline.lines.first { it.productId == 1L }.driftBps
            val importedWorldDrift = afterImport.lines.first { it.productId == 1L }.driftBps
            assertEquals("history=$monthsOfHistory", 0, preview.ignoredCount)
            assertTrue(
                "Expected CSV import to expose higher World PEA drift after $monthsOfHistory months",
                importedWorldDrift > baselineWorldDrift,
            )
            assertTrue(
                "Expected visible positive drift after $monthsOfHistory months",
                importedWorldDrift > 0,
            )
        }
    }

    @Test
    fun holdingFoundOnlyInOtherAccountIsUsedAndReportedForAccountFix() {
        val csv = """
            "date","account_type","category","type","symbol","shares","amount","currency"
            "2026-06-02","DEFAULT","TRADING","BUY","IE00TEST0001","0.9853370000","-84.00","EUR"
            "2026-08-03","DEFAULT","TRADING","BUY","IE00TEST0001","2.9404550000","-240.00","EUR"
            "2026-06-02","PEA","TRADING","BUY","FR00TEST0002","3.0000000000","-30.00","EUR"
        """.trimIndent()

        val preview = RealCsvImporter.preview(
            csv = csv,
            month = "2026-12",
            products = listOf(
                product(id = 1, isin = "IE00TEST0001", accountType = "PEA", name = "Momentum"),
                product(id = 2, isin = "FR00TEST0002", accountType = "PEA", name = "World"),
            ),
        )

        val momentum = preview.holdings.first { it.productId == 1L }
        assertEquals(0, BigDecimal("3.925792").compareTo(momentum.quantity))
        assertEquals("CTO", momentum.fileAccountType)
        assertTrue(momentum.foundInFile)
        assertEquals(mapOf(1L to "CTO"), preview.toAccountTypeFixes())
        assertEquals(null, preview.holdings.first { it.productId == 2L }.fileAccountType)
    }

    @Test
    fun exactAccountWinsOverOtherAccountForSameIsin() {
        val csv = """
            "date","account_type","category","type","symbol","shares","amount","currency"
            "2026-06-02","DEFAULT","TRADING","BUY","FR00TEST0002","5.0000000000","-50.00","EUR"
            "2026-06-02","PEA","TRADING","BUY","FR00TEST0002","3.0000000000","-30.00","EUR"
        """.trimIndent()

        val preview = RealCsvImporter.preview(
            csv = csv,
            month = "2026-12",
            products = listOf(product(id = 1, isin = "FR00TEST0002", accountType = "PEA", name = "World")),
        )

        val holding = preview.holdings.single()
        assertEquals(0, BigDecimal("3").compareTo(holding.quantity))
        assertEquals(null, holding.fileAccountType)
        assertTrue(preview.toAccountTypeFixes().isEmpty())
    }

    @Test
    fun deliveryRowsMoveHoldings() {
        val csv = """
            "date","account_type","category","type","symbol","shares","amount","currency"
            "2026-01-02","DEFAULT","DELIVERY","FREE_RECEIPT","US00TEST0003","2.0000000000","","EUR"
            "2026-02-02","DEFAULT","TRADING","BUY","US00TEST0003","1.0000000000","-10.00","EUR"
            "2026-03-02","DEFAULT","DELIVERY","FREE_DELIVERY","US00TEST0003","-0.5000000000","","EUR"
        """.trimIndent()

        val preview = RealCsvImporter.preview(
            csv = csv,
            month = "2026-12",
            products = listOf(product(id = 1, isin = "US00TEST0003", accountType = "CTO", name = "Stock")),
        )

        assertEquals(0, BigDecimal("2.5").compareTo(preview.holdings.single().quantity))
    }

    @Test
    fun unknownFileResetsNothing() {
        val csv = """
            "date","account_type","category","type","symbol","shares","amount","currency"
            "2026-01-02","PEA","TRADING","BUY","XX00UNKNOWN0","2.0000000000","-20.00","EUR"
        """.trimIndent()

        val preview = RealCsvImporter.preview(
            csv = csv,
            month = "2026-12",
            products = listOf(product(id = 1, isin = "FR00TEST0002", accountType = "PEA", name = "World")),
        )

        assertTrue(preview.holdings.isEmpty())
    }

    @Test
    fun productMissingFromFileIsFlagged() {
        val csv = """
            "date","account_type","category","type","symbol","shares","amount","currency"
            "2026-01-02","PEA","TRADING","BUY","FR00TEST0002","2.0000000000","-20.00","EUR"
        """.trimIndent()

        val preview = RealCsvImporter.preview(
            csv = csv,
            month = "2026-12",
            products = listOf(
                product(id = 1, isin = "FR00TEST0002", accountType = "PEA", name = "World"),
                product(id = 2, isin = "LU00TEST0004", accountType = "PEA", name = "Small caps"),
            ),
        )

        val missing = preview.holdings.first { it.productId == 2L }
        assertEquals(false, missing.foundInFile)
        assertEquals(BigDecimal.ZERO, missing.quantity)
    }

    @Test
    fun missingHeadersReturnsIgnoredPreview() {
        val preview = RealCsvImporter.preview(
            csv = "\"date\",\"symbol\"\n\"2026-04-01\",\"ABC\"",
            month = "2026-04",
            products = listOf(product(id = 1, isin = "ABC", accountType = "PEA", name = "ABC")),
        )

        assertEquals(0, preview.importedCount)
        assertEquals(1, preview.ignoredCount)
    }

    private fun product(
        id: Long,
        isin: String,
        accountType: String,
        name: String,
        targetBps: Int = 10_000,
    ): FinancialProductEntity {
        return FinancialProductEntity(
            id = id,
            name = name,
            accountType = accountType,
            isin = isin,
            targetAllocationBps = targetBps,
            currentQuantity = BigDecimal.ZERO,
            lastPriceCents = 1_000,
            lastPriceCurrency = "EUR",
        )
    }
}
