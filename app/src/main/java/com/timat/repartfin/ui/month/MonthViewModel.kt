package com.timat.repartfin.ui.month

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.timat.repartfin.PreferencesContract
import com.timat.repartfin.data.FinanceRepositoryContract
import com.timat.repartfin.data.MonthOrderException
import com.timat.repartfin.data.local.FinancialProductEntity
import com.timat.repartfin.data.local.MonthlyPurchaseEntity
import com.timat.repartfin.domain.AllocationCalculationResult
import com.timat.repartfin.domain.AllocationCalculator
import com.timat.repartfin.domain.AllocationError
import com.timat.repartfin.domain.MoneyFormatter
import com.timat.repartfin.domain.PriceState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.YearMonth

class MonthViewModel(
    private val repository: FinanceRepositoryContract,
    private val preferences: PreferencesContract,
    private val calculator: AllocationCalculator = AllocationCalculator(),
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    private val currentMonth: () -> YearMonth = { YearMonth.now() },
) : ViewModel() {
    private val _uiState = MutableStateFlow(
        MonthUiState(month = currentMonth(), safetyMarginBps = preferences.safetyMarginBps.value),
    )
    val uiState: StateFlow<MonthUiState> = _uiState.asStateFlow()

    private var activeProducts: List<FinancialProductEntity> = emptyList()
    private var quantityOverrides: Map<Long, BigDecimal> = emptyMap()
    private var amountOverrides: Map<Long, Long> = emptyMap()
    private var recalcJob: Job? = null
    private var draftSaveJob: Job? = null
    private var didRefreshOnLaunch = false

    init {
        viewModelScope.launch {
            val lastValidated = repository.getLastValidatedMonth()?.let(YearMonth::parse)
            val now = currentMonth()
            val initialMonth = if (lastValidated != null && lastValidated >= now) lastValidated else now
            _uiState.update { it.copy(month = initialMonth) }
            repository.observeActiveProducts().collect { products ->
                activeProducts = products
                quantityOverrides = quantityOverrides.filterKeys { id -> products.any { it.id == id } }
                amountOverrides = amountOverrides.filterKeys { id -> products.any { it.id == id } }
                reloadMonth(_uiState.value.month, keepDcaText = true)
            }
        }
        viewModelScope.launch {
            preferences.safetyMarginBps.collect { margin ->
                _uiState.update { it.copy(safetyMarginBps = margin) }
                recalculate()
            }
        }
        viewModelScope.launch {
            val initialProducts = repository.observeActiveProducts().first { it.isNotEmpty() }
            if (!didRefreshOnLaunch) {
                didRefreshOnLaunch = true
                refreshProducts(initialProducts, showMessage = false)
            }
        }
    }

    fun previousMonth() = setMonth(_uiState.value.month.minusMonths(1))

    fun nextMonth() = setMonth(_uiState.value.month.plusMonths(1))

    fun setDcaText(value: String) {
        _uiState.update { it.copy(dcaText = value) }
        recalculate()
        scheduleDraftSave()
    }

    fun setSafetyMarginPercent(value: String) {
        val bps = parsePercentToBps(value) ?: return
        preferences.setSafetyMarginBps(bps)
    }

    fun setQuantityOverride(productId: Long, quantity: BigDecimal?) {
        quantityOverrides = if (quantity == null) {
            quantityOverrides - productId
        } else {
            quantityOverrides + (productId to quantity.setScale(0, RoundingMode.DOWN))
        }
        recalculate()
    }

    /** CTO lines are amount orders: the override is the amount to invest, in cents. */
    fun setAmountOverride(productId: Long, amountCents: Long?) {
        amountOverrides = if (amountCents == null) {
            amountOverrides - productId
        } else {
            amountOverrides + (productId to amountCents.coerceAtLeast(0L))
        }
        recalculate()
    }

    fun refreshPrices() {
        viewModelScope.launch { refreshProducts(activeProducts, showMessage = true) }
    }

    fun snackbarShown() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun openValidation() {
        val state = _uiState.value
        if (!state.canValidate) return
        val dcaCents = MoneyFormatter.parseEuroToCents(state.dcaText) ?: return
        _uiState.update {
            it.copy(
                validation = ValidationDraft(
                    isCorrection = false,
                    budgetCents = state.budgetCents,
                    dcaCents = dcaCents,
                    lines = state.rows.filter { row -> row.hasPurchase }.map { row ->
                        ValidationLine(
                            productId = row.productId,
                            name = row.name,
                            limitPriceCents = row.limitPriceCents,
                            isAmountOrder = row.isAmountOrder,
                            quantityText = MoneyFormatter.formatQuantity(row.quantity),
                            amountText = MoneyFormatter.formatForBroker(row.estimatedCostCents),
                        )
                    },
                ),
            )
        }
    }

    fun openCorrection() {
        val state = _uiState.value
        if (state.status != MonthStatus.Validated || !state.isLastValidated) return
        _uiState.update {
            it.copy(
                validation = ValidationDraft(
                    isCorrection = true,
                    budgetCents = state.validatedDcaCents + state.previousCashCents,
                    dcaCents = state.validatedDcaCents,
                    lines = state.validatedLines.map { line ->
                        ValidationLine(
                            productId = line.productId,
                            name = line.name,
                            limitPriceCents = line.limitPriceCents,
                            isAmountOrder = line.accountType == "CTO",
                            quantityText = MoneyFormatter.formatQuantity(line.quantity),
                            amountText = MoneyFormatter.formatForBroker(line.amountCents),
                        )
                    },
                ),
            )
        }
    }

    fun updateValidationLine(productId: Long, quantityText: String? = null, amountText: String? = null) {
        _uiState.update { state ->
            val draft = state.validation ?: return@update state
            state.copy(
                validation = draft.copy(
                    lines = draft.lines.map { line ->
                        if (line.productId != productId) {
                            line
                        } else {
                            line.copy(
                                quantityText = quantityText ?: line.quantityText,
                                amountText = amountText ?: line.amountText,
                            )
                        }
                    },
                ),
            )
        }
    }

    fun dismissValidation() {
        _uiState.update { it.copy(validation = null) }
    }

    fun confirmValidation() {
        val state = _uiState.value
        val draft = state.validation ?: return
        if (draft.error != null || state.isSaving) return
        val month = state.month
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            val purchases = draft.lines.mapNotNull { line ->
                val quantity = line.quantity ?: return@mapNotNull null
                val amount = line.amountCents ?: return@mapNotNull null
                if (quantity <= BigDecimal.ZERO) return@mapNotNull null
                MonthlyPurchaseEntity(
                    month = month.toString(),
                    productId = line.productId,
                    quantity = quantity,
                    priceCents = amount.toBigDecimal().divide(quantity, 0, RoundingMode.HALF_UP).toLong(),
                    investedAmountCents = amount,
                    limitPriceCents = line.limitPriceCents,
                )
            }
            val message = try {
                repository.validateMonth(
                    month = month.toString(),
                    dcaAmountCents = draft.dcaCents,
                    cashRemainingCents = draft.cashRemainingCents,
                    purchases = purchases,
                )
                quantityOverrides = emptyMap()
                amountOverrides = emptyMap()
                "Mois validé · ${MoneyFormatter.formatCents(draft.cashRemainingCents)} reportés."
            } catch (error: MonthOrderException) {
                error.message
            }
            _uiState.update { it.copy(isSaving = false, validation = null, snackbarMessage = message) }
            reloadMonth(month, keepDcaText = false)
        }
    }

    fun reopenMonth() {
        val state = _uiState.value
        if (state.status != MonthStatus.Validated || !state.isLastValidated || state.isSaving) return
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            val message = try {
                repository.unvalidateMonth(state.month.toString())
                "Mois rouvert : les achats ont été retirés des positions."
            } catch (error: MonthOrderException) {
                error.message
            }
            _uiState.update { it.copy(isSaving = false, snackbarMessage = message) }
            reloadMonth(state.month, keepDcaText = false)
        }
    }

    private fun setMonth(month: YearMonth) {
        quantityOverrides = emptyMap()
        amountOverrides = emptyMap()
        viewModelScope.launch { reloadMonth(month, keepDcaText = false) }
    }

    private suspend fun reloadMonth(month: YearMonth, keepDcaText: Boolean) {
        val monthKey = month.toString()
        val plan = repository.getPlan(monthKey)
        val lastValidated = repository.getLastValidatedMonth()
        val previousCashCents = repository.getCarryoverCashBefore(monthKey)
        val status = when {
            plan?.isValidated == true -> MonthStatus.Validated
            lastValidated != null && monthKey < lastValidated -> MonthStatus.Locked
            else -> MonthStatus.Draft
        }
        val validatedLines = if (status == MonthStatus.Validated) {
            val names = repository.observeAllProducts().first().associateBy { it.id }
            repository.getPurchasesForMonth(monthKey).map { purchase ->
                val product = names[purchase.productId]
                ValidatedLine(
                    productId = purchase.productId,
                    name = product?.name ?: "Produit supprimé",
                    accountType = product?.accountType.orEmpty(),
                    quantity = purchase.quantity,
                    unitPriceCents = purchase.priceCents,
                    amountCents = purchase.investedAmountCents,
                    limitPriceCents = purchase.limitPriceCents,
                )
            }
        } else {
            emptyList()
        }
        val fallbackDca = (plan?.dcaAmountCents ?: repository.getPreviousDcaAmountBefore(monthKey))
            ?.let(MoneyFormatter::formatForBroker)
            .orEmpty()
        _uiState.update { state ->
            val sameMonth = state.month == month
            state.copy(
                month = month,
                status = status,
                isLastValidated = status == MonthStatus.Validated && lastValidated == monthKey,
                validatedAtMillis = plan?.validatedAtMillis,
                dcaText = if (keepDcaText && sameMonth && state.dcaText.isNotBlank()) state.dcaText else fallbackDca,
                previousCashCents = previousCashCents,
                validatedLines = validatedLines,
                validatedDcaCents = plan?.dcaAmountCents ?: 0L,
                validatedInvestedCents = validatedLines.sumOf { it.amountCents },
                validatedCashRemainingCents = plan?.cashRemainingCents ?: 0L,
                hasProducts = activeProducts.isNotEmpty(),
                isLoading = false,
            )
        }
        recalculate()
    }

    private fun scheduleDraftSave() {
        draftSaveJob?.cancel()
        draftSaveJob = viewModelScope.launch {
            delay(DRAFT_SAVE_DELAY_MS)
            val state = _uiState.value
            if (state.status != MonthStatus.Draft) return@launch
            val cents = MoneyFormatter.parseEuroToCents(state.dcaText) ?: return@launch
            repository.saveDraftDca(state.month.toString(), cents)
        }
    }

    private fun recalculate() {
        recalcJob?.cancel()
        val state = _uiState.value
        val products = activeProducts
        val overrides = quantityOverrides
        val amounts = amountOverrides
        recalcJob = viewModelScope.launch {
            val computed = withContext(computeDispatcher) { compute(state, products, overrides, amounts) }
            _uiState.update { current ->
                if (current.month != state.month || current.dcaText != state.dcaText) {
                    current
                } else {
                    computed(current)
                }
            }
        }
    }

    /** Pure computation; returns a reducer applied on the latest state. */
    private fun compute(
        state: MonthUiState,
        products: List<FinancialProductEntity>,
        overrides: Map<Long, BigDecimal>,
        amounts: Map<Long, Long>,
    ): (MonthUiState) -> MonthUiState {
        val dcaCents = MoneyFormatter.parseEuroToCents(state.dcaText)
        val hasDca = dcaCents != null && dcaCents > 0L
        val budgetCents = (dcaCents ?: 0L) + state.previousCashCents
        val staleNames = products.filter { it.isStale() }.map { it.name }
        val warnings = buildList {
            if (staleNames.isNotEmpty()) {
                add("Cours de plus de $STALE_DAYS jours : ${staleNames.joinToString()}. Actualisez avant de passer vos ordres.")
            }
        }
        val base: (MonthUiState) -> MonthUiState = { current ->
            current.copy(
                hasDca = hasDca,
                budgetCents = budgetCents,
                warnings = warnings,
                hasProducts = products.isNotEmpty(),
            )
        }
        if (state.status != MonthStatus.Draft) return { base(it).copy(rows = emptyList(), blockingError = null) }
        if (products.isEmpty()) {
            return { base(it).copy(rows = emptyList(), blockingError = null) }
        }
        if (state.dcaText.isNotBlank() && dcaCents == null) {
            return { base(it).copy(rows = emptyList(), blockingError = "Montant invalide.") }
        }
        if (!hasDca) {
            return { base(it).copy(rows = emptyList(), blockingError = null, totalReservedCents = 0L, totalEstimatedCents = 0L) }
        }
        val missingPrice = products.filter { it.lastPriceCents == null || it.lastPriceCurrency != "EUR" }
        if (missingPrice.isNotEmpty()) {
            return {
                base(it).copy(
                    rows = emptyList(),
                    blockingError = "Cours EUR indisponible pour ${missingPrice.joinToString { p -> p.name }}. " +
                        "Actualisez, ou corrigez le symbole dans Portefeuille.",
                )
            }
        }
        val result = calculator.calculate(
            products = products.mapNotNull { it.toAllocationProduct() },
            validatedPurchases = emptyList(),
            monthlyDcaCents = budgetCents,
            quantityOverrides = overrides,
            amountOverridesCents = amounts,
            safetyMarginBps = state.safetyMarginBps,
        )
        return when (result) {
            is AllocationCalculationResult.Error -> { current ->
                base(current).copy(
                    rows = emptyList(),
                    blockingError = result.reason.userMessage(products) ?: result.message,
                )
            }

            is AllocationCalculationResult.Success -> { current ->
                val lines = result.lines.associateBy { it.productId }
                base(current).copy(
                    rows = products.map { product ->
                        val line = lines.getValue(product.id)
                        MonthRow(
                            productId = product.id,
                            name = product.name,
                            accountType = product.accountType,
                            isin = product.isin,
                            quantity = line.proposedQuantity,
                            isOverridden = product.id in overrides || product.id in amounts,
                            isAmountOrder = line.isAmountOrder,
                            marketPriceCents = line.marketPriceCents,
                            limitPriceCents = line.priceCents.takeUnless { line.isAmountOrder },
                            estimatedCostCents = line.estimatedCostCents,
                            reservedCents = line.proposedAmountCents,
                            currentAllocationBps = line.currentAllocationBps,
                            afterAllocationBps = line.estimatedAllocationBps,
                            targetAllocationBps = line.targetAllocationBps,
                            priceFetchedAtMillis = product.lastPriceFetchedAtMillis,
                            isPriceStale = product.isStale(),
                        )
                    }.sortedWith(compareByDescending<MonthRow> { it.hasPurchase }.thenByDescending { it.targetAllocationBps }),
                    totalReservedCents = result.totalInvestedCents,
                    totalEstimatedCents = result.totalEstimatedCostCents,
                    cashAfterReserveCents = result.cashRemainingCents,
                    blockingError = null,
                )
            }
        }
    }

    private fun AllocationError.userMessage(products: List<FinancialProductEntity>): String? = when (this) {
        AllocationError.InvalidTargetSum -> {
            val total = products.sumOf { it.targetAllocationBps }
            "Les cibles totalisent ${MoneyFormatter.formatBps(total)} au lieu de 100 %. Ajustez-les dans Portefeuille."
        }
        AllocationError.OverrideExceedsBudget -> "Les quantités forcées dépassent le budget du mois."
        else -> null
    }

    private suspend fun refreshProducts(products: List<FinancialProductEntity>, showMessage: Boolean) {
        if (products.isEmpty()) return
        _uiState.update { it.copy(isRefreshingPrices = true) }
        val quotes = products.map { product ->
            try {
                repository.refreshPrice(product)
            } catch (error: kotlin.coroutines.cancellation.CancellationException) {
                throw error
            } catch (_: Exception) {
                null
            }
        }
        val fresh = quotes.count { it?.state == PriceState.Fresh && it.priceCents != null && it.currency == "EUR" }
        _uiState.update {
            it.copy(
                isRefreshingPrices = false,
                snackbarMessage = if (showMessage) refreshMessage(fresh, products.size) else it.snackbarMessage,
            )
        }
    }

    private fun FinancialProductEntity.isStale(): Boolean {
        val fetchedAt = lastPriceFetchedAtMillis ?: return lastPriceCents != null
        return clockMillis() - fetchedAt > STALE_DAYS * 24L * 60L * 60L * 1000L
    }

    class Factory(
        private val repository: FinanceRepositoryContract,
        private val preferences: PreferencesContract,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MonthViewModel(repository, preferences) as T
        }
    }

    private companion object {
        const val DRAFT_SAVE_DELAY_MS = 600L
        const val STALE_DAYS = 3
    }
}

internal fun parsePercentToBps(value: String): Int? {
    val percent = value.trim().replace(',', '.').toBigDecimalOrNull() ?: return null
    if (percent < BigDecimal.ZERO || percent > BigDecimal(100)) return null
    return percent.movePointRight(2).setScale(0, RoundingMode.HALF_UP).intValueExact()
}

private fun refreshMessage(fresh: Int, total: Int): String = when (fresh) {
    total -> if (total == 1) "Cours actualisé." else "$total cours actualisés."
    0 -> "Aucun cours récent obtenu ; cours enregistrés conservés."
    else -> "$fresh/$total cours actualisés ; autres cours conservés."
}
