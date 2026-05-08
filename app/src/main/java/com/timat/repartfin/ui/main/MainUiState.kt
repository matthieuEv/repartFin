package com.timat.repartfin.ui.main

import com.timat.repartfin.domain.AllocationError
import com.timat.repartfin.data.RealCsvImportPreview
import java.math.BigDecimal
import java.time.YearMonth

data class MainUiState(
    val month: YearMonth = YearMonth.now(),
    val dcaText: String = "",
    val rows: List<MainProductRow> = emptyList(),
    val previousCashCents: Long = 0L,
    val availableBudgetCents: Long = 0L,
    val cashRemainingCents: Long = 0L,
    val totalInvestedCents: Long = 0L,
    val isLoading: Boolean = true,
    val isRefreshingPrices: Boolean = false,
    val isValidated: Boolean = false,
    val snackbarMessage: String? = null,
    val realCsvImportPreview: RealCsvImportPreview? = null,
    val realCsvImportCashText: String = "",
    val realCsvImportReplaceConfirmed: Boolean = false,
    val error: String? = null,
    val calculationError: AllocationError? = null,
)

data class MainProductRow(
    val productId: Long,
    val name: String,
    val accountType: String,
    val isin: String,
    val targetAllocationBps: Int,
    val priceCents: Long?,
    val calculationPriceCents: Long?,
    val priceCurrency: String?,
    val proposedQuantity: BigDecimal,
    val proposedAmountCents: Long,
    val estimatedAllocationBps: Int,
    val driftBps: Int,
)
