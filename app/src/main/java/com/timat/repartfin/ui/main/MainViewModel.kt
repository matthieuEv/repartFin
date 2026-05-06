package com.timat.repartfin.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.timat.repartfin.data.FinanceRepositoryContract
import com.timat.repartfin.data.local.FinancialProductEntity
import com.timat.repartfin.data.local.MonthlyPurchaseEntity
import com.timat.repartfin.domain.AllocationCalculationResult
import com.timat.repartfin.domain.AllocationCalculator
import com.timat.repartfin.domain.MoneyFormatter
import com.timat.repartfin.domain.PriceState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.YearMonth

class MainViewModel(
    private val repository: FinanceRepositoryContract,
    private val calculator: AllocationCalculator = AllocationCalculator(),
) : ViewModel() {
    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var products: List<FinancialProductEntity> = emptyList()
    private var quantityOverrides = mutableMapOf<Long, String>()
    private var priceStates = mutableMapOf<Long, PriceState>()

    init {
        viewModelScope.launch {
            repository.observeActiveProducts().collectLatest { activeProducts ->
                products = activeProducts
                reloadMonth(_uiState.value.month, keepDcaText = true)
            }
        }
    }

    fun previousMonth() {
        setMonth(_uiState.value.month.minusMonths(1))
    }

    fun nextMonth() {
        setMonth(_uiState.value.month.plusMonths(1))
    }

    fun setDcaText(value: String) {
        _uiState.update { it.copy(dcaText = value) }
        recalculate()
    }

    fun updateQuantity(productId: Long, value: String) {
        quantityOverrides[productId] = value
        recalculate()
    }

    fun clearManualQuantities() {
        quantityOverrides.clear()
        recalculate()
    }

    fun refreshPrices() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingPrices = true, error = null) }
            products.forEach { product ->
                val quote = repository.refreshPrice(product)
                priceStates[product.id] = quote.state
            }
            _uiState.update { it.copy(isRefreshingPrices = false) }
        }
    }

    fun validateMonth() {
        val state = _uiState.value
        val dcaCents = MoneyFormatter.parseEuroToCents(state.dcaText) ?: run {
            _uiState.update { it.copy(error = "Montant DCA invalide.") }
            return
        }
        val rows = state.rows
        if (rows.isEmpty()) {
            _uiState.update { it.copy(error = "Ajoutez au moins un produit actif.") }
            return
        }
        if (state.calculationError != null) {
            _uiState.update { it.copy(error = state.error ?: "La proposition est invalide.") }
            return
        }
        if (rows.any { it.priceCents == null || it.priceCurrency != "EUR" }) {
            _uiState.update { it.copy(error = "Tous les produits doivent avoir un prix EUR disponible.") }
            return
        }

        viewModelScope.launch {
            val purchases = rows
                .filter { it.proposedQuantity > 0L }
                .map { row ->
                    val price = row.priceCents ?: 0L
                    MonthlyPurchaseEntity(
                        month = state.month.toString(),
                        productId = row.productId,
                        quantity = row.proposedQuantity,
                        priceCents = price,
                        investedAmountCents = price * row.proposedQuantity,
                    )
                }
            repository.validateMonth(
                month = state.month.toString(),
                dcaAmountCents = dcaCents,
                purchases = purchases,
            )
            quantityOverrides.clear()
            reloadMonth(state.month.plusMonths(1), keepDcaText = false)
        }
    }

    private fun setMonth(month: YearMonth) {
        viewModelScope.launch {
            quantityOverrides.clear()
            reloadMonth(month, keepDcaText = false)
        }
    }

    private suspend fun reloadMonth(month: YearMonth, keepDcaText: Boolean) {
        val plan = repository.getPlan(month.toString())
        _uiState.update {
            it.copy(
                month = month,
                dcaText = if (keepDcaText) {
                    it.dcaText
                } else {
                    plan?.dcaAmountCents?.let(MoneyFormatter::formatCentsInput).orEmpty()
                },
                isValidated = plan?.isValidated == true,
                isLoading = false,
            )
        }
        recalculate()
    }

    private fun recalculate() {
        val state = _uiState.value
        val dcaCents = MoneyFormatter.parseEuroToCents(state.dcaText)
        if (dcaCents == null) {
            _uiState.update { it.copy(error = "Montant DCA invalide.", calculationError = null) }
            return
        }

        viewModelScope.launch {
            val previousPurchases = repository.getValidatedPurchasesBefore(state.month.toString())
            val invalidPriceProduct = products.firstOrNull {
                it.lastPriceCents == null || it.lastPriceCurrency != "EUR"
            }
            if (invalidPriceProduct != null) {
                _uiState.update {
                    it.copy(
                        rows = products.map { product -> product.toFallbackRow() },
                        cashRemainingCents = dcaCents,
                        totalInvestedCents = 0L,
                        error = "Prix EUR indisponible pour ${invalidPriceProduct.name}.",
                        calculationError = null,
                    )
                }
                return@launch
            }

            val overrides = quantityOverrides.mapNotNull { (productId, text) ->
                if (text.isBlank()) {
                    productId to 0L
                } else {
                    text.toLongOrNull()?.let { productId to it }
                }
            }.toMap()
            if (overrides.size != quantityOverrides.size) {
                _uiState.update { it.copy(error = "Quantité manuelle invalide.", calculationError = null) }
                return@launch
            }

            val result = calculator.calculate(
                products = products.mapNotNull { it.toAllocationProduct() },
                validatedPurchases = previousPurchases,
                monthlyDcaCents = dcaCents,
                quantityOverrides = overrides,
            )
            when (result) {
                is AllocationCalculationResult.Error -> {
                    _uiState.update {
                        it.copy(
                            rows = products.map { product -> product.toFallbackRow() },
                            cashRemainingCents = dcaCents,
                            totalInvestedCents = 0L,
                            error = result.message,
                            calculationError = result.reason,
                        )
                    }
                }

                is AllocationCalculationResult.Success -> {
                    val linesByProduct = result.lines.associateBy { it.productId }
                    _uiState.update {
                        it.copy(
                            rows = products.map { product ->
                                val line = linesByProduct.getValue(product.id)
                                MainProductRow(
                                    productId = product.id,
                                    name = product.name,
                                    accountType = product.accountType,
                                    isin = product.isin,
                                    targetAllocationBps = product.targetAllocationBps,
                                    priceCents = product.lastPriceCents,
                                    priceCurrency = product.lastPriceCurrency,
                                    priceState = priceStates[product.id] ?: PriceState.Cached,
                                    quantityText = quantityOverrides[product.id] ?: line.proposedQuantity.toString(),
                                    proposedQuantity = line.proposedQuantity,
                                    proposedAmountCents = line.proposedAmountCents,
                                    estimatedAllocationBps = line.estimatedAllocationBps,
                                    driftBps = line.driftBps,
                                )
                            },
                            cashRemainingCents = result.cashRemainingCents,
                            totalInvestedCents = result.totalInvestedCents,
                            error = null,
                            calculationError = null,
                        )
                    }
                }
            }
        }
    }

    private fun FinancialProductEntity.toFallbackRow(): MainProductRow {
        return MainProductRow(
            productId = id,
            name = name,
            accountType = accountType,
            isin = isin,
            targetAllocationBps = targetAllocationBps,
            priceCents = lastPriceCents,
            priceCurrency = lastPriceCurrency,
            priceState = if (lastPriceCents == null) PriceState.Unavailable else PriceState.Cached,
            quantityText = quantityOverrides[id].orEmpty(),
            proposedQuantity = quantityOverrides[id]?.toLongOrNull() ?: 0L,
            proposedAmountCents = (quantityOverrides[id]?.toLongOrNull() ?: 0L) * (lastPriceCents ?: 0L),
            estimatedAllocationBps = 0,
            driftBps = -targetAllocationBps,
        )
    }

    class Factory(
        private val repository: FinanceRepositoryContract,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(repository) as T
        }
    }
}
