package com.timat.repartfin.domain

import java.math.BigDecimal

enum class AccountType {
    PEA,
    CTO,
}

enum class PriceState {
    Fresh,
    Cached,
    Unavailable,
}

data class PriceQuote(
    val priceCents: Long?,
    val currency: String,
    val symbol: String?,
    val fetchedAtMillis: Long?,
    val state: PriceState,
)

data class AllocationProduct(
    val id: Long,
    val name: String,
    val targetAllocationBps: Int,
    val currentQuantity: BigDecimal,
    val priceCents: Long,
    val accountType: AccountType = AccountType.PEA,
)

data class ValidatedPurchase(
    val productId: Long,
    val quantity: BigDecimal,
)

data class AllocationLine(
    val productId: Long,
    val proposedQuantity: BigDecimal,
    /**
     * Limit price: market price plus safety margin, rounded up to the cent.
     * For an amount order (CTO), the market price: no margin needed.
     */
    val priceCents: Long,
    /** Amount reserved at the limit price; for an amount order, the amount to invest. */
    val proposedAmountCents: Long,
    /** Allocation after purchase, at market prices. */
    val estimatedAllocationBps: Int,
    val targetAllocationBps: Int,
    val driftBps: Int,
    val marketPriceCents: Long = priceCents,
    /** Expected cost at the market price. */
    val estimatedCostCents: Long = proposedAmountCents,
    /** Allocation before this month's purchase, at market prices. */
    val currentAllocationBps: Int = 0,
    /** CTO line: the order is an amount in EUR and [proposedQuantity] is a fractional estimate. */
    val isAmountOrder: Boolean = false,
)

sealed interface AllocationCalculationResult {
    data class Success(
        val lines: List<AllocationLine>,
        /** Budget left once every order is reserved at its limit price. */
        val cashRemainingCents: Long,
        /** Total reserved at limit prices. */
        val totalInvestedCents: Long,
        /** Total expected cost at market prices. */
        val totalEstimatedCostCents: Long = totalInvestedCents,
    ) : AllocationCalculationResult

    data class Error(
        val reason: AllocationError,
        val message: String,
    ) : AllocationCalculationResult
}

enum class AllocationError {
    NoActiveProduct,
    InvalidTargetSum,
    InvalidPrice,
    InvalidSafetyMargin,
    InvalidOverride,
    OverrideExceedsBudget,
}
