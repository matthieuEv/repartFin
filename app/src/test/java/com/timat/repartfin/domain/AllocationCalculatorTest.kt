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
