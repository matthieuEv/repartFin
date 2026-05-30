package com.timat.repartfin.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.timat.repartfin.data.FinanceRepositoryContract
import com.timat.repartfin.data.RealCsvImporter
import com.timat.repartfin.data.local.FinancialProductEntity
import com.timat.repartfin.data.local.MonthlyPurchaseEntity
import com.timat.repartfin.domain.AllocationCalculationResult
import com.timat.repartfin.domain.AllocationCalculator
import com.timat.repartfin.domain.MoneyFormatter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.YearMonth

class MainViewModel(
    private val repository: FinanceRepositoryContract,
    private val calculator: AllocationCalculator = AllocationCalculator(),
) : ViewModel() {
    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var products: List<FinancialProductEntity> = emptyList()
    private var didRefreshPricesOnLaunch = false

    init {
        viewModelScope.launch {
            val initialMonth = repository.getLastValidatedMonth()?.let(YearMonth::parse) ?: YearMonth.now()
            _uiState.update { it.copy(month = initialMonth) }
            repository.observeActiveProducts().collectLatest { activeProducts ->
                products = activeProducts
                reloadMonth(_uiState.value.month, keepDcaText = true)
            }
        }
        viewModelScope.launch {
            val initialProducts = repository.observeActiveProducts().first { it.isNotEmpty() }
            if (!didRefreshPricesOnLaunch) {
                didRefreshPricesOnLaunch = true
                refreshProducts(initialProducts, showSuccessMessage = false)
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

    fun refreshPrices() {
        viewModelScope.launch {
            refreshProducts(products, showSuccessMessage = true)
        }
    }

    fun snackbarShown() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun previewRealCsvImport(csv: String) {
        val state = _uiState.value
        val preview = RealCsvImporter.preview(
            csv = csv,
            month = state.month.toString(),
            products = products,
        )
        _uiState.update {
            it.copy(
                realCsvImportPreview = preview,
                realCsvImportCashText = "",
                realCsvImportReplaceConfirmed = false,
                error = null,
            )
        }
    }

    fun realCsvImportFailed(message: String) {
        _uiState.update { it.copy(error = message) }
    }

    fun setRealCsvImportCashText(value: String) {
        _uiState.update { it.copy(realCsvImportCashText = value, error = null) }
    }

    fun setRealCsvImportReplaceConfirmed(value: Boolean) {
        _uiState.update { it.copy(realCsvImportReplaceConfirmed = value, error = null) }
    }

    fun cancelRealCsvImport() {
        _uiState.update {
            it.copy(
                realCsvImportPreview = null,
                realCsvImportCashText = "",
                realCsvImportReplaceConfirmed = false,
            )
        }
    }

    fun applyRealCsvImport() {
        val state = _uiState.value
        val preview = state.realCsvImportPreview ?: return
        val dcaCents = MoneyFormatter.parseEuroToCents(state.dcaText) ?: run {
            _uiState.update { it.copy(error = "Montant DCA invalide.") }
            return
        }
        val realCashCents = MoneyFormatter.parseEuroToCents(state.realCsvImportCashText) ?: run {
            _uiState.update { it.copy(error = "Cash restant réel invalide.") }
            return
        }
        if (realCashCents < 0L) {
            _uiState.update { it.copy(error = "Cash restant réel invalide.") }
            return
        }
        if (preview.purchases.isEmpty()) {
            _uiState.update { it.copy(error = "Aucune ligne d'achat reconnue dans ce CSV.") }
            return
        }
        if (state.isValidated && !state.realCsvImportReplaceConfirmed) {
            _uiState.update { it.copy(error = "Confirmez le remplacement du mois déjà validé.") }
            return
        }

        viewModelScope.launch {
            repository.validateMonth(
                month = state.month.toString(),
                dcaAmountCents = dcaCents,
                cashRemainingCents = realCashCents,
                purchases = preview.toMonthlyPurchases(),
            )
            _uiState.update {
                it.copy(
                    realCsvImportPreview = null,
                    realCsvImportCashText = "",
                    realCsvImportReplaceConfirmed = false,
                    snackbarMessage = "CSV réel importé.",
                )
            }
            reloadMonth(state.month, keepDcaText = true)
        }
    }

    private suspend fun refreshProducts(
        productsToRefresh: List<FinancialProductEntity>,
        showSuccessMessage: Boolean,
    ) {
        if (productsToRefresh.isEmpty()) return
        _uiState.update { it.copy(isRefreshingPrices = true, error = null) }
        productsToRefresh.forEach { product ->
            repository.refreshPrice(product)
        }
        _uiState.update {
            it.copy(
                isRefreshingPrices = false,
                snackbarMessage = if (showSuccessMessage) {
                    "Prix des lignes actualisés."
                } else {
                    it.snackbarMessage
                },
            )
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
                .filter { it.proposedQuantity > BigDecimal.ZERO }
                .map { row ->
                    MonthlyPurchaseEntity(
                        month = state.month.toString(),
                        productId = row.productId,
                        quantity = row.proposedQuantity,
                        priceCents = row.calculationPriceCents ?: 0L,
                        investedAmountCents = row.proposedAmountCents,
                    )
                }
            repository.validateMonth(
                month = state.month.toString(),
                dcaAmountCents = dcaCents,
                cashRemainingCents = state.cashRemainingCents,
                purchases = purchases,
            )
            reloadMonth(state.month.plusMonths(1), keepDcaText = false)
        }
    }

    private fun setMonth(month: YearMonth) {
        viewModelScope.launch {
            reloadMonth(month, keepDcaText = false)
        }
    }

    private suspend fun reloadMonth(month: YearMonth, keepDcaText: Boolean) {
        val monthKey = month.toString()
        val plan = repository.getPlan(monthKey)
        val previousDcaAmountCents = repository.getPreviousDcaAmountBefore(monthKey)
        val previousCashCents = repository.getCarryoverCashBefore(monthKey)
        _uiState.update { state ->
            val fallbackDcaText = (plan?.dcaAmountCents ?: previousDcaAmountCents)
                ?.let(MoneyFormatter::formatCentsInput)
                .orEmpty()
            state.copy(
                month = month,
                dcaText = if (keepDcaText && state.dcaText.isNotBlank()) {
                    state.dcaText
                } else {
                    fallbackDcaText
                },
                previousCashCents = previousCashCents,
                isValidated = plan?.isValidated == true,
                isLoading = false,
            )
        }
        recalculate()
    }

    private fun recalculate() {
        viewModelScope.launch {
            recalculate(
                sourceState = _uiState.value,
                sourceProducts = products,
            )
        }
    }

    private suspend fun recalculate(
        sourceState: MainUiState,
        sourceProducts: List<FinancialProductEntity>,
    ) {
        val dcaCents = MoneyFormatter.parseEuroToCents(sourceState.dcaText)
        if (dcaCents == null) {
            _uiState.update {
                it.copy(
                    error = "Montant DCA invalide.",
                    calculationError = null,
                )
            }
            return
        }

        val availableBudgetCents = dcaCents + sourceState.previousCashCents
        val previousPurchases = repository.getValidatedPurchasesBefore(sourceState.month.toString())
        val invalidPriceProduct = sourceProducts.firstOrNull {
            it.lastPriceCents == null || it.lastPriceCurrency != "EUR"
        }
        if (invalidPriceProduct != null) {
            _uiState.update {
                it.copy(
                    rows = sourceProducts.map { product -> product.toFallbackRow() },
                    availableBudgetCents = availableBudgetCents,
                    cashRemainingCents = availableBudgetCents,
                    totalInvestedCents = 0L,
                    error = "Prix EUR indisponible pour ${invalidPriceProduct.name}.",
                    calculationError = null,
                )
            }
            return
        }

        val result = calculator.calculate(
            products = sourceProducts.mapNotNull { it.toAllocationProduct() },
            validatedPurchases = previousPurchases,
            monthlyDcaCents = availableBudgetCents,
        )
        when (result) {
            is AllocationCalculationResult.Error -> {
                _uiState.update {
                    it.copy(
                        rows = sourceProducts.map { product -> product.toFallbackRow() },
                        availableBudgetCents = availableBudgetCents,
                        cashRemainingCents = availableBudgetCents,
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
                        rows = sourceProducts.map { product ->
                            val line = linesByProduct.getValue(product.id)
                            MainProductRow(
                                productId = product.id,
                                name = product.name,
                                accountType = product.accountType,
                                isin = product.isin,
                                targetAllocationBps = product.targetAllocationBps,
                                priceCents = product.lastPriceCents,
                                calculationPriceCents = line.priceCents,
                                priceCurrency = product.lastPriceCurrency,
                                proposedQuantity = line.proposedQuantity,
                                proposedAmountCents = line.proposedAmountCents,
                                estimatedAllocationBps = line.estimatedAllocationBps,
                                driftBps = line.driftBps,
                            )
                        },
                        availableBudgetCents = availableBudgetCents,
                        cashRemainingCents = result.cashRemainingCents,
                        totalInvestedCents = result.totalInvestedCents,
                        error = null,
                        calculationError = null,
                    )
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
            calculationPriceCents = lastPriceCents,
            priceCurrency = lastPriceCurrency,
            proposedQuantity = BigDecimal.ZERO,
            proposedAmountCents = 0L,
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
