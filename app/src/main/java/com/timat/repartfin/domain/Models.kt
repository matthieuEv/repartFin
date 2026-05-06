package com.timat.repartfin.domain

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
    val initialQuantity: Long,
    val priceCents: Long,
)

data class ValidatedPurchase(
    val productId: Long,
    val quantity: Long,
)

data class AllocationLine(
    val productId: Long,
    val proposedQuantity: Long,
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
    InvalidOverride,
    OverrideExceedsBudget,
}
