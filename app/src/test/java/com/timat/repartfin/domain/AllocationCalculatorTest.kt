package com.timat.repartfin.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class AllocationCalculatorTest {
    private val calculator = AllocationCalculator()

    @Test
    fun dcaBelowExpensiveProductBuysNoShareAndReturnsCash() {
        val result = calculator.calculate(
            products = listOf(product(id = 1, targetBps = 10_000, priceCents = 20_000)),
            validatedPurchases = emptyList(),
            monthlyDcaCents = 5_000,
        )

        val success = result as AllocationCalculationResult.Success
        assertEquals(BigDecimal.ZERO, success.lines.single().proposedQuantity)
        assertEquals(5_000L, success.cashRemainingCents)
    }

    @Test
    fun underWeightedProductGetsPriorityAcrossHistoricPurchases() {
        val result = calculator.calculate(
            products = listOf(
                product(id = 1, targetBps = 5_000, currentQuantity = 10, priceCents = 1_000),
                product(id = 2, targetBps = 5_000, currentQuantity = 0, priceCents = 1_000),
            ),
            validatedPurchases = listOf(ValidatedPurchase(productId = 1, quantity = 5.bd())),
            monthlyDcaCents = 3_000,
        )

        val success = result as AllocationCalculationResult.Success
        assertEquals(BigDecimal.ZERO, success.lines.first { it.productId == 1L }.proposedQuantity)
        assertEquals(3.bd(), success.lines.first { it.productId == 2L }.proposedQuantity)
    }

    @Test
    fun historicPurchasesAreIncludedInEstimatedAllocation() {
        val result = calculator.calculate(
            products = listOf(
                product(id = 1, targetBps = 5_000, currentQuantity = 1, priceCents = 1_000),
                product(id = 2, targetBps = 5_000, currentQuantity = 1, priceCents = 1_000),
            ),
            validatedPurchases = listOf(ValidatedPurchase(productId = 1, quantity = 2.bd())),
            monthlyDcaCents = 0,
        )

        val success = result as AllocationCalculationResult.Success
        assertEquals(7_500, success.lines.first { it.productId == 1L }.estimatedAllocationBps)
        assertEquals(2_500, success.lines.first { it.productId == 2L }.estimatedAllocationBps)
    }

    @Test
    fun insufficientRemainingBudgetDoesNotBuyImpossibleShare() {
        val result = calculator.calculate(
            products = listOf(
                product(id = 1, targetBps = 5_000, priceCents = 700),
                product(id = 2, targetBps = 5_000, priceCents = 700),
            ),
            validatedPurchases = emptyList(),
            monthlyDcaCents = 1_000,
        )

        val success = result as AllocationCalculationResult.Success
        assertEquals(1.bd(), success.lines.sumOfBigDecimal { it.proposedQuantity })
        assertEquals(300L, success.cashRemainingCents)
    }

    @Test
    fun peaProductsUseCentPricesWithoutWholeEuroRounding() {
        val result = calculator.calculate(
            products = listOf(
                product(
                    id = 1,
                    targetBps = 10_000,
                    priceCents = 1_551,
                    accountType = AccountType.PEA,
                ),
            ),
            validatedPurchases = emptyList(),
            monthlyDcaCents = 3_200,
        )

        val success = result as AllocationCalculationResult.Success
        val line = success.lines.single()
        assertEquals(1_551L, line.priceCents)
        assertEquals(2.bd(), line.proposedQuantity)
        assertEquals(3_102L, line.proposedAmountCents)
        assertEquals(98L, success.cashRemainingCents)
    }

    @Test
    fun peaProductPricedBelowBudgetUnitCostDoesNotBuyImpossibleShare() {
        val result = calculator.calculate(
            products = listOf(
                product(
                    id = 1,
                    targetBps = 10_000,
                    priceCents = 1_010,
                    accountType = AccountType.PEA,
                ),
            ),
            validatedPurchases = emptyList(),
            monthlyDcaCents = 1_000,
        )

        val success = result as AllocationCalculationResult.Success
        val line = success.lines.single()
        assertEquals(1_010L, line.priceCents)
        assertEquals(BigDecimal.ZERO, line.proposedQuantity)
        assertEquals(1_000L, success.cashRemainingCents)
    }

    @Test
    fun peaProductWithSafetyMarginGetsCentRoundedLimitPrice() {
        val result = calculator.calculate(
            products = listOf(
                product(
                    id = 1,
                    targetBps = 10_000,
                    priceCents = 624,
                    accountType = AccountType.PEA,
                ),
            ),
            validatedPurchases = emptyList(),
            monthlyDcaCents = 100_000,
            safetyMarginBps = 200,
        )

        val success = result as AllocationCalculationResult.Success
        assertEquals(637L, success.lines.single().priceCents)
    }

    @Test
    fun estimatedCostUsesMarketPriceWhileProposedAmountUsesLimitPrice() {
        val result = calculator.calculate(
            products = listOf(
                product(
                    id = 1,
                    targetBps = 10_000,
                    priceCents = 624,
                    accountType = AccountType.PEA,
                ),
            ),
            validatedPurchases = emptyList(),
            monthlyDcaCents = 5_000,
            safetyMarginBps = 200,
        )

        val success = result as AllocationCalculationResult.Success
        val line = success.lines.single()
        // 637 limit = ceil(624 * 1.02); 7 shares fit (8 * 637 = 5096 > 5000).
        assertEquals(7.bd(), line.proposedQuantity)
        assertEquals(624L, line.marketPriceCents)
        assertEquals(637L, line.priceCents)
        assertEquals(line.proposedQuantity.toLong() * 637L, line.proposedAmountCents)
        assertEquals(line.proposedQuantity.toLong() * 624L, line.estimatedCostCents)
        assertEquals(4_368L, success.totalEstimatedCostCents)
        assertEquals(4_459L, success.totalInvestedCents)
    }

    @Test
    fun totalInvestedNeverExceedsBudgetAndCashAccountsForTheRest() {
        val budgetCents = 30_000L
        val result = calculator.calculate(
            products = listOf(
                product(id = 1, targetBps = 6_000, priceCents = 583, accountType = AccountType.PEA),
                product(id = 2, targetBps = 1_000, priceCents = 508, accountType = AccountType.CTO),
                product(id = 3, targetBps = 1_000, priceCents = 3_517, accountType = AccountType.PEA),
                product(id = 4, targetBps = 1_000, priceCents = 36_884, accountType = AccountType.CTO),
                product(id = 5, targetBps = 1_000, priceCents = 8_107, accountType = AccountType.PEA),
            ),
            validatedPurchases = emptyList(),
            monthlyDcaCents = budgetCents,
            safetyMarginBps = 200,
        )

        val success = result as AllocationCalculationResult.Success
        assertTrue(success.totalInvestedCents <= budgetCents)
        assertEquals(budgetCents, success.totalInvestedCents + success.cashRemainingCents)
        assertEquals(
            success.lines.sumOf { it.proposedAmountCents },
            success.totalInvestedCents,
        )
    }

    @Test
    fun ctoLineIsAnAmountToTheCentWithoutMargin() {
        val result = calculator.calculate(
            products = listOf(product(id = 1, targetBps = 10_000, priceCents = 1_551, accountType = AccountType.CTO)),
            validatedPurchases = emptyList(),
            monthlyDcaCents = 3_200,
            safetyMarginBps = 200,
        )

        val line = (result as AllocationCalculationResult.Success).lines.single()
        assertTrue(line.isAmountOrder)
        assertEquals(1_551L, line.priceCents)
        assertEquals(3_200L, line.proposedAmountCents)
        assertEquals(3_200L, line.estimatedCostCents)
        assertEquals(BigDecimal("2.063185"), line.proposedQuantity)
        assertEquals(0L, result.cashRemainingCents)
    }

    @Test
    fun peaLimitPriceKeepsSafetyMarginRoundedUp() {
        val result = calculator.calculate(
            products = listOf(product(id = 1, targetBps = 10_000, priceCents = 1_000)),
            validatedPurchases = emptyList(),
            monthlyDcaCents = 2_000,
            safetyMarginBps = 200,
        )

        val success = result as AllocationCalculationResult.Success
        assertEquals(1_020L, success.lines.single().priceCents)
        assertEquals(BigDecimal.ONE, success.lines.single().proposedQuantity)
        assertEquals(980L, success.cashRemainingCents)
    }

    @Test
    fun mixedPortfolioGivesCtoItsShareAndCarriesOnlyPeaRounding() {
        val result = calculator.calculate(
            products = listOf(
                product(id = 1, targetBps = 9_000, priceCents = 700),
                product(id = 2, targetBps = 1_000, priceCents = 7_700, accountType = AccountType.CTO),
            ),
            validatedPurchases = emptyList(),
            monthlyDcaCents = 50_000,
            safetyMarginBps = 200,
        )

        val success = result as AllocationCalculationResult.Success
        val pea = success.lines.first { it.productId == 1L }
        val cto = success.lines.first { it.productId == 2L }
        assertEquals(5_000L, cto.proposedAmountCents)
        assertEquals(714L, pea.priceCents)
        assertEquals(63.bd(), pea.proposedQuantity)
        assertEquals(50_000L - 5_000L - 63 * 714L, success.cashRemainingCents)
        assertEquals(50_000L, success.totalInvestedCents + success.cashRemainingCents)
    }

    @Test
    fun underweightCtoLineCatchesUpBeforeOverweightPea() {
        val result = calculator.calculate(
            products = listOf(
                product(id = 1, targetBps = 9_000, priceCents = 700, currentQuantity = 300),
                product(id = 2, targetBps = 1_000, priceCents = 7_700, accountType = AccountType.CTO),
            ),
            validatedPurchases = emptyList(),
            monthlyDcaCents = 10_000,
        )

        val success = result as AllocationCalculationResult.Success
        assertEquals(10_000L, success.lines.first { it.productId == 2L }.proposedAmountCents)
        assertEquals(BigDecimal.ZERO, success.lines.first { it.productId == 1L }.proposedQuantity)
    }

    @Test
    fun ctoAmountBelowOneEuroIsSkipped() {
        val result = calculator.calculate(
            products = listOf(
                product(id = 1, targetBps = 9_950, priceCents = 100),
                product(id = 2, targetBps = 50, priceCents = 7_700, accountType = AccountType.CTO),
            ),
            validatedPurchases = emptyList(),
            monthlyDcaCents = 1_000,
        )

        val success = result as AllocationCalculationResult.Success
        assertEquals(0L, success.lines.first { it.productId == 2L }.proposedAmountCents)
        assertEquals(BigDecimal.ZERO, success.lines.first { it.productId == 2L }.proposedQuantity)
    }

    @Test
    fun ctoAmountOverrideIsExactAndLocked() {
        val result = calculator.calculate(
            products = listOf(
                product(id = 1, targetBps = 5_000, priceCents = 700),
                product(id = 2, targetBps = 5_000, priceCents = 7_700, accountType = AccountType.CTO),
            ),
            validatedPurchases = emptyList(),
            monthlyDcaCents = 10_000,
            amountOverridesCents = mapOf(2L to 1_234L),
        )

        val success = result as AllocationCalculationResult.Success
        assertEquals(1_234L, success.lines.first { it.productId == 2L }.proposedAmountCents)
        assertEquals(10_000L, success.totalInvestedCents + success.cashRemainingCents)
        assertTrue(success.lines.first { it.productId == 1L }.proposedQuantity > BigDecimal.ZERO)
    }

    @Test
    fun optimizerCarriesCashWhenNextShareWorsensAllocation() {
        val result = calculator.calculate(
            products = listOf(
                product(id = 1, targetBps = 6_000, priceCents = 583),
                product(id = 2, targetBps = 1_000, priceCents = 508),
                product(id = 3, targetBps = 1_000, priceCents = 3_517),
                product(id = 4, targetBps = 1_000, priceCents = 36_884),
                product(id = 5, targetBps = 1_000, priceCents = 8_107),
            ),
            validatedPurchases = emptyList(),
            monthlyDcaCents = 30_000,
        )

        val success = result as AllocationCalculationResult.Success
        assertTrue(success.totalInvestedCents > 20_000)
        assertTrue(success.cashRemainingCents > 508L)
        assertTrue(success.lines.first { it.productId == 3L }.proposedQuantity > BigDecimal.ZERO)
    }


    @Test
    fun examplePortfolioConvergesOverThreeSixTwelveAndTwentyFourMonths() {
        val threeMonths = simulateExamplePortfolio(months = 3, monthlyDcaCents = { 30_000 })
        val sixMonths = simulateExamplePortfolio(months = 6, monthlyDcaCents = { 30_000 })
        val twelveMonths = simulateExamplePortfolio(months = 12, monthlyDcaCents = { 30_000 })
        val twentyFourMonths = simulateExamplePortfolio(months = 24, monthlyDcaCents = { 30_000 })

        assertMaxReachableDriftAtMost(threeMonths, 2_200)
        assertMaxReachableDriftAtMost(sixMonths, 1_500)
        assertMaxReachableDriftAtMost(twelveMonths, 900)
        assertMaxReachableDriftAtMost(twentyFourMonths, 500)
        assertTrue(twentyFourMonths.quantityByProduct.getValue(4L) > BigDecimal.ZERO)
    }

    @Test
    fun examplePortfolioConvergesWithChangingPrices() {
        val result = simulateExamplePortfolio(
            months = 24,
            monthlyDcaCents = { 30_000 },
            monthlyPrices = { monthIndex ->
                examplePrices.mapValues { (productId, price) ->
                    when (productId) {
                        1L -> price + monthIndex * 4L
                        2L -> price + monthIndex * 2L
                        3L -> price + monthIndex * 18L
                        4L -> price - monthIndex * 75L
                        5L -> price + monthIndex * 25L
                        else -> price
                    }
                }
            },
        )

        assertMaxReachableDriftAtMost(result, 650)
        assertTrue(result.quantityByProduct.getValue(4L) > BigDecimal.ZERO)
    }

    @Test
    fun examplePortfolioConvergesWithChangingDca() {
        val result = simulateExamplePortfolio(
            months = 24,
            monthlyDcaCents = { monthIndex ->
                when {
                    monthIndex < 6 -> 15_000L
                    monthIndex < 12 -> 30_000L
                    monthIndex < 18 -> 45_000L
                    else -> 25_000L
                }
            },
        )

        assertMaxReachableDriftAtMost(result, 700)
        assertTrue(result.totalInvestedCents > 650_000L)
        assertTrue(result.quantityByProduct.getValue(4L) > BigDecimal.ZERO)
    }

    @Test
    fun targetAllocationsMustSumToOneHundredPercent() {
        val result = calculator.calculate(
            products = listOf(
                product(id = 1, targetBps = 6_000, priceCents = 1_000),
                product(id = 2, targetBps = 3_000, priceCents = 1_000),
            ),
            validatedPurchases = emptyList(),
            monthlyDcaCents = 1_000,
        )

        val error = result as AllocationCalculationResult.Error
        assertEquals(AllocationError.InvalidTargetSum, error.reason)
    }

    @Test
    fun manualOverridesAreExactAndBudgetChecked() {
        val result = calculator.calculate(
            products = listOf(
                product(id = 1, targetBps = 5_000, priceCents = 1_000),
                product(id = 2, targetBps = 5_000, priceCents = 1_000),
            ),
            validatedPurchases = emptyList(),
            monthlyDcaCents = 3_000,
            quantityOverrides = mapOf(1L to 2.bd()),
        )

        val success = result as AllocationCalculationResult.Success
        assertEquals(2.bd(), success.lines.first { it.productId == 1L }.proposedQuantity)
        assertTrue(success.lines.first { it.productId == 2L }.proposedQuantity <= BigDecimal.ONE)

        val error = calculator.calculate(
            products = listOf(product(id = 1, targetBps = 10_000, priceCents = 1_000)),
            validatedPurchases = emptyList(),
            monthlyDcaCents = 1_000,
            quantityOverrides = mapOf(1L to 2.bd()),
        ) as AllocationCalculationResult.Error
        assertEquals(AllocationError.OverrideExceedsBudget, error.reason)
    }


    private fun simulateExamplePortfolio(
        months: Int,
        monthlyDcaCents: (monthIndex: Int) -> Long,
        monthlyPrices: (monthIndex: Int) -> Map<Long, Long> = { examplePrices },
    ): SimulationResult {
        val purchases = mutableListOf<ValidatedPurchase>()
        var finalProducts = exampleProducts(examplePrices)
        var finalResult: AllocationCalculationResult.Success? = null
        var totalInvested = 0L
        var carryoverCents = 0L
        var maxAvailableBudgetCents = 0L

        repeat(months) { monthIndex ->
            finalProducts = exampleProducts(monthlyPrices(monthIndex))
            val availableBudgetCents = monthlyDcaCents(monthIndex) + carryoverCents
            maxAvailableBudgetCents = maxOf(maxAvailableBudgetCents, availableBudgetCents)
            val result = calculator.calculate(
                products = finalProducts,
                validatedPurchases = purchases,
                monthlyDcaCents = availableBudgetCents,
            ) as AllocationCalculationResult.Success
            finalResult = result
            carryoverCents = result.cashRemainingCents
            totalInvested += result.totalInvestedCents
            purchases += result.lines
                .filter { it.proposedQuantity > BigDecimal.ZERO }
                .map { ValidatedPurchase(it.productId, it.proposedQuantity) }
        }

        val quantities = finalProducts.associate { product ->
            product.id to purchases.filter { it.productId == product.id }.sumOfBigDecimal { it.quantity }
        }
        val totalValue = finalProducts.sumOfBigDecimal { product -> quantities.getValue(product.id) * product.priceCents.toBigDecimal() }
        val allocationByProduct = finalProducts.associate { product ->
            val value = quantities.getValue(product.id) * product.priceCents.toBigDecimal()
            product.id to if (totalValue == BigDecimal.ZERO) {
                0
            } else {
                value.multiply(10_000.toBigDecimal()).divide(totalValue, 8, java.math.RoundingMode.HALF_UP).toInt()
            }
        }
        return SimulationResult(
            products = finalProducts,
            quantityByProduct = quantities,
            allocationByProduct = allocationByProduct,
            lastMonth = finalResult ?: error("No simulation result"),
            totalInvestedCents = totalInvested,
            maxAvailableBudgetCents = maxAvailableBudgetCents,
        )
    }

    private fun assertMaxReachableDriftAtMost(result: SimulationResult, maxDriftBps: Int) {
        val reachableProductIds = result.products
            .filter { it.priceCents <= result.maxAvailableBudgetCents }
            .map { it.id }
            .toSet()
        val maxDrift = result.products
            .filter { it.id in reachableProductIds }
            .maxOf { product ->
                kotlin.math.abs(result.allocationByProduct.getValue(product.id) - product.targetAllocationBps)
            }
        assertTrue(
            "Expected reachable max drift <= $maxDriftBps bps, was $maxDrift bps",
            maxDrift <= maxDriftBps,
        )
    }

    private fun exampleProducts(prices: Map<Long, Long>): List<AllocationProduct> {
        return listOf(
            AllocationProduct(1L, "EXEMPLE", 6_000, currentQuantity = BigDecimal.ZERO, priceCents = prices.getValue(1L)),
            AllocationProduct(2L, "EXEMPLE_1", 1_000, currentQuantity = BigDecimal.ZERO, priceCents = prices.getValue(2L)),
            AllocationProduct(3L, "EXEMPLE_2", 1_000, currentQuantity = BigDecimal.ZERO, priceCents = prices.getValue(3L)),
            AllocationProduct(4L, "EXEMPLE_3", 1_000, currentQuantity = BigDecimal.ZERO, priceCents = prices.getValue(4L)),
            AllocationProduct(5L, "EXEMPLE_4", 1_000, currentQuantity = BigDecimal.ZERO, priceCents = prices.getValue(5L)),
        )
    }

    private data class SimulationResult(
        val products: List<AllocationProduct>,
        val quantityByProduct: Map<Long, BigDecimal>,
        val allocationByProduct: Map<Long, Int>,
        val lastMonth: AllocationCalculationResult.Success,
        val totalInvestedCents: Long,
        val maxAvailableBudgetCents: Long,
    )

    private companion object {
        val examplePrices = mapOf(
            1L to 583L,
            2L to 508L,
            3L to 3_517L,
            4L to 36_884L,
            5L to 8_107L,
        )
    }

    private fun product(
        id: Long,
        targetBps: Int,
        currentQuantity: Long = 0,
        priceCents: Long,
        accountType: AccountType = AccountType.PEA,
    ): AllocationProduct {
        return AllocationProduct(
            id = id,
            name = "Product $id",
            targetAllocationBps = targetBps,
            currentQuantity = currentQuantity.bd(),
            priceCents = priceCents,
            accountType = accountType,
        )
    }
}

private fun Long.bd(): BigDecimal = toBigDecimal()

private fun Int.bd(): BigDecimal = toBigDecimal()

private fun <T> Iterable<T>.sumOfBigDecimal(selector: (T) -> BigDecimal): BigDecimal {
    return fold(BigDecimal.ZERO) { total, item -> total + selector(item) }
}
