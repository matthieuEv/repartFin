package com.timat.repartfin.ui.main

import com.timat.repartfin.domain.AllocationError
import com.timat.repartfin.domain.PriceState
import java.time.YearMonth

data class MainUiState(
    val month: YearMonth = YearMonth.now(),
    val dcaText: String = "",
    val rows: List<MainProductRow> = emptyList(),
    val cashRemainingCents: Long = 0L,
    val totalInvestedCents: Long = 0L,
    val isLoading: Boolean = true,
    val isRefreshingPrices: Boolean = false,
    val isValidated: Boolean = false,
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
    val priceCurrency: String?,
    val priceState: PriceState,
    val quantityText: String,
    val proposedQuantity: Long,
    val proposedAmountCents: Long,
    val estimatedAllocationBps: Int,
    val driftBps: Int,
)
