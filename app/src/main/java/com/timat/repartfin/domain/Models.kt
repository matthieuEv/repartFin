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
    val accountType: AccountType = AccountType.CTO,
)

data class ValidatedPurchase(
    val productId: Long,
    val quantity: BigDecimal,
)

data class AllocationLine(
    val productId: Long,
    val proposedQuantity: BigDecimal,
    val priceCents: Long,
    val proposedAmountCents: Long,
    val estimatedAllocationBps: Int,
    val targetAllocationBps: Int,
    val driftBps: Int,
)

sealed interface AllocationCalculationResult {
    data class Success(
        val lines: List<AllocationLine>,
        val cashRemainingCents: Long,
        val totalInvestedCents: Long,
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
