package com.timat.repartfin.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
        assertEquals(0L, success.lines.single().proposedQuantity)
        assertEquals(5_000L, success.cashRemainingCents)
    }

    @Test
    fun underWeightedProductGetsPriorityAcrossHistoricPurchases() {
        val result = calculator.calculate(
            products = listOf(
                product(id = 1, targetBps = 5_000, initialQuantity = 10, priceCents = 1_000),
                product(id = 2, targetBps = 5_000, initialQuantity = 0, priceCents = 1_000),
            ),
            validatedPurchases = listOf(ValidatedPurchase(productId = 1, quantity = 5)),
            monthlyDcaCents = 3_000,
        )

        val success = result as AllocationCalculationResult.Success
        assertEquals(0L, success.lines.first { it.productId == 1L }.proposedQuantity)
        assertEquals(3L, success.lines.first { it.productId == 2L }.proposedQuantity)
    }

    @Test
    fun historicPurchasesAreIncludedInEstimatedAllocation() {
        val result = calculator.calculate(
            products = listOf(
                product(id = 1, targetBps = 5_000, initialQuantity = 1, priceCents = 1_000),
                product(id = 2, targetBps = 5_000, initialQuantity = 1, priceCents = 1_000),
            ),
            validatedPurchases = listOf(ValidatedPurchase(productId = 1, quantity = 2)),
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
        assertEquals(1L, success.lines.sumOf { it.proposedQuantity })
        assertEquals(300L, success.cashRemainingCents)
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
        assertTrue(success.lines.first { it.productId == 3L }.proposedQuantity > 0L)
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
        assertTrue(twentyFourMonths.quantityByProduct.getValue(4L) > 0L)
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
        assertTrue(result.quantityByProduct.getValue(4L) > 0L)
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
        assertTrue(result.quantityByProduct.getValue(4L) > 0L)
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
            quantityOverrides = mapOf(1L to 2L),
        )

        val success = result as AllocationCalculationResult.Success
        assertEquals(2L, success.lines.first { it.productId == 1L }.proposedQuantity)
        assertTrue(success.lines.first { it.productId == 2L }.proposedQuantity <= 1L)

        val error = calculator.calculate(
            products = listOf(product(id = 1, targetBps = 10_000, priceCents = 1_000)),
            validatedPurchases = emptyList(),
            monthlyDcaCents = 1_000,
            quantityOverrides = mapOf(1L to 2L),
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
                .filter { it.proposedQuantity > 0L }
                .map { ValidatedPurchase(it.productId, it.proposedQuantity) }
        }

        val quantities = finalProducts.associate { product ->
            product.id to purchases.filter { it.productId == product.id }.sumOf { it.quantity }
        }
        val totalValue = finalProducts.sumOf { product -> quantities.getValue(product.id) * product.priceCents }
        val allocationByProduct = finalProducts.associate { product ->
            val value = quantities.getValue(product.id) * product.priceCents
            product.id to if (totalValue == 0L) 0 else (value * 10_000.0 / totalValue).toInt()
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
            AllocationProduct(1L, "EXEMPLE", 6_000, initialQuantity = 0L, priceCents = prices.getValue(1L)),
            AllocationProduct(2L, "EXEMPLE_1", 1_000, initialQuantity = 0L, priceCents = prices.getValue(2L)),
            AllocationProduct(3L, "EXEMPLE_2", 1_000, initialQuantity = 0L, priceCents = prices.getValue(3L)),
            AllocationProduct(4L, "EXEMPLE_3", 1_000, initialQuantity = 0L, priceCents = prices.getValue(4L)),
            AllocationProduct(5L, "EXEMPLE_4", 1_000, initialQuantity = 0L, priceCents = prices.getValue(5L)),
        )
    }

    private data class SimulationResult(
        val products: List<AllocationProduct>,
        val quantityByProduct: Map<Long, Long>,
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
        initialQuantity: Long = 0,
        priceCents: Long,
    ): AllocationProduct {
        return AllocationProduct(
            id = id,
            name = "Product $id",
            targetAllocationBps = targetBps,
            initialQuantity = initialQuantity,
            priceCents = priceCents,
        )
    }
}
