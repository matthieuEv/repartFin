package com.timat.repartfin.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.timat.repartfin.data.FinanceRepositoryContract
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.YearMonth

data class HistoryUiState(
    val months: List<HistoryMonth> = emptyList(),
    val totalInvestedCents: Long = 0L,
    val isLoading: Boolean = true,
)

data class HistoryMonth(
    val month: YearMonth,
    val dcaCents: Long,
    val investedCents: Long,
    val cashRemainingCents: Long,
    val validatedAtMillis: Long?,
    val purchases: List<HistoryPurchase>,
)

data class HistoryPurchase(
    val name: String,
    val quantity: BigDecimal,
    val unitPriceCents: Long,
    val amountCents: Long,
)

class HistoryViewModel(
    private val repository: FinanceRepositoryContract,
) : ViewModel() {
    private val _uiState = MutableStateFlow(HistoryUiState())
    val uiState: StateFlow<HistoryUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                repository.observeValidatedPlans(),
                repository.observeAllProducts(),
            ) { plans, products -> plans to products.associateBy { it.id } }
                .collect { (plans, productsById) ->
                    val purchasesByMonth = repository.getAllPurchases().groupBy { it.month }
                    val months = plans.map { plan ->
                        val purchases = purchasesByMonth[plan.month].orEmpty().map { purchase ->
                            HistoryPurchase(
                                name = productsById[purchase.productId]?.name ?: "Produit supprimé",
                                quantity = purchase.quantity,
                                unitPriceCents = purchase.priceCents,
                                amountCents = purchase.investedAmountCents,
                            )
                        }
                        HistoryMonth(
                            month = YearMonth.parse(plan.month),
                            dcaCents = plan.dcaAmountCents,
                            investedCents = purchases.sumOf { it.amountCents },
                            cashRemainingCents = plan.cashRemainingCents,
                            validatedAtMillis = plan.validatedAtMillis,
                            purchases = purchases.sortedByDescending { it.amountCents },
                        )
                    }
                    _uiState.update {
                        HistoryUiState(
                            months = months,
                            totalInvestedCents = months.sumOf { month -> month.investedCents },
                            isLoading = false,
                        )
                    }
                }
        }
    }

    class Factory(private val repository: FinanceRepositoryContract) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = HistoryViewModel(repository) as T
    }
}
