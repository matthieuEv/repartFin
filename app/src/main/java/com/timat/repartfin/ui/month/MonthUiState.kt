package com.timat.repartfin.ui.month

import java.math.BigDecimal
import java.time.YearMonth

enum class MonthStatus {
    /** Month that can still be prepared and validated. */
    Draft,

    /** Month already validated: shows what was bought, frozen. */
    Validated,

    /** Past month left unvalidated, earlier than the last validated one: read only. */
    Locked,
}

data class MonthUiState(
    val month: YearMonth = YearMonth.now(),
    val status: MonthStatus = MonthStatus.Draft,
    val isLastValidated: Boolean = false,
    val validatedAtMillis: Long? = null,
    val dcaText: String = "",
    val hasDca: Boolean = false,
    val safetyMarginBps: Int = 200,
    val previousCashCents: Long = 0L,
    val budgetCents: Long = 0L,
    val rows: List<MonthRow> = emptyList(),
    val totalReservedCents: Long = 0L,
    val totalEstimatedCents: Long = 0L,
    val cashAfterReserveCents: Long = 0L,
    val warnings: List<String> = emptyList(),
    val blockingError: String? = null,
    val validatedLines: List<ValidatedLine> = emptyList(),
    val validatedDcaCents: Long = 0L,
    val validatedInvestedCents: Long = 0L,
    val validatedCashRemainingCents: Long = 0L,
    val validation: ValidationDraft? = null,
    val hasProducts: Boolean = true,
    val isLoading: Boolean = true,
    val isRefreshingPrices: Boolean = false,
    val isSaving: Boolean = false,
    val snackbarMessage: String? = null,
) {
    val canValidate: Boolean
        get() = status == MonthStatus.Draft &&
            hasDca &&
            blockingError == null &&
            rows.isNotEmpty() &&
            !isRefreshingPrices &&
            !isSaving
}

data class MonthRow(
    val productId: Long,
    val name: String,
    val accountType: String,
    val isin: String,
    val quantity: BigDecimal,
    val isOverridden: Boolean,
    val marketPriceCents: Long?,
    val limitPriceCents: Long?,
    val estimatedCostCents: Long,
    val reservedCents: Long,
    val currentAllocationBps: Int,
    val afterAllocationBps: Int,
    val targetAllocationBps: Int,
    val priceFetchedAtMillis: Long?,
    val isPriceStale: Boolean,
    /** CTO: order placed as an amount in EUR, [quantity] is a fractional estimate. */
    val isAmountOrder: Boolean = false,
) {
    val hasPurchase: Boolean get() = quantity > BigDecimal.ZERO
}

data class ValidatedLine(
    val productId: Long,
    val name: String,
    val accountType: String,
    val quantity: BigDecimal,
    val unitPriceCents: Long,
    val amountCents: Long,
    val limitPriceCents: Long?,
)

/** Editable "what I really bought" sheet. Pre-filled with the proposal or saved purchases. */
data class ValidationDraft(
    val isCorrection: Boolean,
    val budgetCents: Long,
    val dcaCents: Long,
    val lines: List<ValidationLine>,
) {
    val totalCents: Long get() = lines.sumOf { it.amountCents ?: 0L }
    val cashRemainingCents: Long get() = budgetCents - totalCents
    val error: String?
        get() = when {
            lines.any { it.quantity == null || it.amountCents == null } -> "Quantité ou montant invalide."
            lines.any { (it.quantity ?: BigDecimal.ZERO) > BigDecimal.ZERO && (it.amountCents ?: 0L) <= 0L } ->
                "Indiquez le montant payé pour chaque ligne achetée."
            cashRemainingCents < 0L -> "Le total dépasse le budget du mois."
            else -> null
        }
}

data class ValidationLine(
    val productId: Long,
    val name: String,
    val limitPriceCents: Long?,
    val isAmountOrder: Boolean = false,
    val quantityText: String,
    val amountText: String,
) {
    val quantity: BigDecimal? get() = com.timat.repartfin.domain.MoneyFormatter.parseQuantity(quantityText.ifBlank { "0" })
    val amountCents: Long? get() = com.timat.repartfin.domain.MoneyFormatter.parseEuroToCents(amountText.ifBlank { "0" })
}
