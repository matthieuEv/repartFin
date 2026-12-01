package com.timat.repartfin.ui.portfolio

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.timat.repartfin.data.FinanceRepositoryContract
import com.timat.repartfin.data.RealCsvImportPreview
import com.timat.repartfin.data.RealCsvImporter
import com.timat.repartfin.data.SaveProductResult
import com.timat.repartfin.data.local.FinancialProductEntity
import com.timat.repartfin.domain.AccountType
import com.timat.repartfin.domain.MoneyFormatter
import com.timat.repartfin.domain.PriceState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.YearMonth

data class PortfolioUiState(
    val rows: List<PortfolioRow> = emptyList(),
    val archived: List<FinancialProductEntity> = emptyList(),
    val totalValueCents: Long = 0L,
    val targetSumBps: Int = 0,
    val editor: ProductEditorState? = null,
    val csvPreview: CsvSyncPreview? = null,
    val isRefreshing: Boolean = false,
    val snackbar: PortfolioSnackbar? = null,
    val isLoading: Boolean = true,
)

data class PortfolioRow(
    val product: FinancialProductEntity,
    val valueCents: Long?,
    val currentBps: Int,
    val targetBps: Int,
) {
    val driftBps: Int get() = currentBps - targetBps
}

data class PortfolioSnackbar(
    val message: String,
    /** When set, the snackbar offers "Annuler", which restores this archived product. */
    val undoRestoreProductId: Long? = null,
)

data class ProductEditorState(
    val productId: Long? = null,
    val name: String = "",
    val accountType: AccountType = AccountType.PEA,
    val isin: String = "",
    val targetPercent: String = "",
    val quantity: String = "0",
    val remainingBps: Int = 0,
    val error: String? = null,
    val isSaving: Boolean = false,
) {
    val isNew: Boolean get() = productId == null
}

data class CsvSyncPreview(
    val preview: RealCsvImportPreview,
    val changes: List<CsvSyncChange>,
)

data class CsvSyncChange(
    val productId: Long,
    val name: String,
    val before: BigDecimal,
    val after: BigDecimal,
    val foundInFile: Boolean = true,
    /** Account the ISIN really sits in, when the product is configured on the other one. */
    val accountFrom: String? = null,
    val accountTo: String? = null,
)

class PortfolioViewModel(
    private val repository: FinanceRepositoryContract,
) : ViewModel() {
    private val _uiState = MutableStateFlow(PortfolioUiState())
    val uiState: StateFlow<PortfolioUiState> = _uiState.asStateFlow()

    private var products: List<FinancialProductEntity> = emptyList()

    init {
        viewModelScope.launch {
            repository.observeAllProducts().collect { all ->
                products = all
                val active = all.filter { it.isActive }
                val values = active.associate { it.id to it.valueCents() }
                val total = values.values.sumOf { it ?: 0L }
                _uiState.update { state ->
                    state.copy(
                        rows = active.map { product ->
                            val value = values[product.id]
                            PortfolioRow(
                                product = product,
                                valueCents = value,
                                currentBps = if (total > 0L && value != null) {
                                    (value * 10_000.0 / total).let(Math::round).toInt()
                                } else {
                                    0
                                },
                                targetBps = product.targetAllocationBps,
                            )
                        }.sortedByDescending { it.targetBps },
                        archived = all.filterNot { it.isActive },
                        totalValueCents = total,
                        targetSumBps = active.sumOf { it.targetAllocationBps },
                        isLoading = false,
                    )
                }
            }
        }
    }

    fun startAdd() {
        val remaining = (10_000 - _uiState.value.targetSumBps).coerceAtLeast(0)
        _uiState.update {
            it.copy(
                editor = ProductEditorState(
                    remainingBps = remaining,
                    targetPercent = if (remaining > 0) MoneyFormatter.formatBpsInput(remaining) else "",
                ),
            )
        }
    }

    fun startEdit(product: FinancialProductEntity) {
        val othersBps = _uiState.value.targetSumBps - if (product.isActive) product.targetAllocationBps else 0
        _uiState.update {
            it.copy(
                editor = ProductEditorState(
                    productId = product.id,
                    name = product.name,
                    accountType = product.account,
                    isin = product.isin,
                    targetPercent = MoneyFormatter.formatBpsInput(product.targetAllocationBps),
                    quantity = MoneyFormatter.formatQuantity(product.currentQuantity),
                    remainingBps = (10_000 - othersBps).coerceAtLeast(0),
                ),
            )
        }
    }

    fun updateEditor(block: ProductEditorState.() -> ProductEditorState) {
        _uiState.update { state -> state.copy(editor = state.editor?.block()?.copy(error = null)) }
    }

    fun dismissEditor() {
        _uiState.update { it.copy(editor = null) }
    }

    fun saveEditor() {
        val editor = _uiState.value.editor ?: return
        val isin = editor.isin.trim().uppercase()
        val targetBps = com.timat.repartfin.ui.month.parsePercentToBps(editor.targetPercent)
        val quantity = MoneyFormatter.parseQuantity(editor.quantity.ifBlank { "0" })
        val error = when {
            editor.name.isBlank() -> "Nom obligatoire."
            !IsinValidator.isValid(isin) -> "ISIN invalide (12 caractères, clé de contrôle incorrecte)."
            targetBps == null -> "Cible invalide (0 à 100 %)."
            quantity == null -> "Quantité détenue invalide."
            else -> null
        }
        if (error != null) {
            _uiState.update { it.copy(editor = editor.copy(error = error)) }
            return
        }
        _uiState.update { it.copy(editor = editor.copy(isSaving = true)) }
        viewModelScope.launch {
            val existing = products.firstOrNull { it.id == editor.productId }
            val sameIsin = existing?.isin == isin
            val toSave = FinancialProductEntity(
                id = editor.productId ?: 0L,
                name = editor.name.trim(),
                accountType = editor.accountType.name,
                isin = isin,
                targetAllocationBps = targetBps!!,
                currentQuantity = quantity!!,
                yahooSymbol = existing?.yahooSymbol.takeIf { sameIsin },
                lastPriceCents = existing?.lastPriceCents.takeIf { sameIsin },
                lastPriceCurrency = existing?.lastPriceCurrency.takeIf { sameIsin },
                lastPriceFetchedAtMillis = existing?.lastPriceFetchedAtMillis.takeIf { sameIsin },
                isActive = true,
            )
            when (val result = repository.saveProduct(toSave)) {
                is SaveProductResult.DuplicateIsin -> _uiState.update {
                    it.copy(editor = editor.copy(isSaving = false, error = "Cet ISIN est déjà utilisé par « ${result.existingName} »."))
                }

                is SaveProductResult.Saved -> {
                    _uiState.update { it.copy(editor = null) }
                    if (!sameIsin || toSave.lastPriceCents == null) {
                        val quote = runCatching { repository.refreshPrice(toSave.copy(id = result.productId)) }.getOrNull()
                        if (quote == null || quote.state != PriceState.Fresh || quote.currency != "EUR") {
                            showSnackbar("Enregistré, mais aucun cours EUR trouvé pour ${toSave.name}.")
                        }
                    }
                }
            }
        }
    }

    fun archive(product: FinancialProductEntity) {
        _uiState.update { it.copy(editor = null) }
        viewModelScope.launch {
            repository.removeProduct(product)
            _uiState.update {
                it.copy(snackbar = PortfolioSnackbar("${product.name} archivé.", undoRestoreProductId = product.id))
            }
        }
    }

    fun restore(productId: Long) {
        viewModelScope.launch { repository.restoreProduct(productId) }
    }

    fun refreshAll() {
        val active = products.filter { it.isActive }
        if (active.isEmpty()) return
        _uiState.update { it.copy(isRefreshing = true) }
        viewModelScope.launch {
            val fresh = active.count { product ->
                val quote = runCatching { repository.refreshPrice(product) }.getOrNull()
                quote?.state == PriceState.Fresh && quote.currency == "EUR"
            }
            _uiState.update { it.copy(isRefreshing = false) }
            showSnackbar(if (fresh == active.size) "Cours actualisés." else "$fresh/${active.size} cours actualisés.")
        }
    }

    fun previewCsv(csv: String) {
        val preview = RealCsvImporter.preview(csv, YearMonth.now().toString(), products)
        val holdings = preview.holdings.associateBy { it.productId }
        val changes = products.filter { it.isActive && it.id in holdings }.map { product ->
            val holding = holdings.getValue(product.id)
            CsvSyncChange(
                productId = product.id,
                name = product.name,
                before = product.currentQuantity,
                after = holding.quantity,
                foundInFile = holding.foundInFile,
                accountFrom = holding.fileAccountType?.let { product.accountType },
                accountTo = holding.fileAccountType,
            )
        }
        _uiState.update { it.copy(csvPreview = CsvSyncPreview(preview, changes)) }
    }

    fun csvFailed(message: String) = showSnackbar(message)

    fun dismissCsv() {
        _uiState.update { it.copy(csvPreview = null) }
    }

    fun applyCsv() {
        val preview = _uiState.value.csvPreview ?: return
        val quantities = preview.changes.associate { it.productId to it.after }
        val accountFixes = preview.changes.mapNotNull { change -> change.accountTo?.let { change.productId to it } }.toMap()
        _uiState.update { it.copy(csvPreview = null) }
        if (quantities.isEmpty()) {
            showSnackbar("Aucune position reconnue pour vos lignes.")
            return
        }
        viewModelScope.launch {
            repository.syncCurrentQuantities(quantities, accountFixes)
            showSnackbar("Positions synchronisées.")
        }
    }

    fun snackbarShown() {
        _uiState.update { it.copy(snackbar = null) }
    }

    private fun showSnackbar(message: String) {
        _uiState.update { it.copy(snackbar = PortfolioSnackbar(message)) }
    }

    private fun FinancialProductEntity.valueCents(): Long? {
        val price = lastPriceCents ?: return null
        if (lastPriceCurrency != "EUR") return null
        return currentQuantity.multiply(price.toBigDecimal()).setScale(0, RoundingMode.HALF_UP).toLong()
    }

    class Factory(private val repository: FinanceRepositoryContract) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = PortfolioViewModel(repository) as T
    }
}

/** ISO 6166 check: 2 letters, 9 alphanumerics, 1 Luhn check digit. */
object IsinValidator {
    private val Pattern = Regex("^[A-Z]{2}[A-Z0-9]{9}[0-9]$")

    fun isValid(isin: String): Boolean {
        if (!Pattern.matches(isin)) return false
        val digits = buildString {
            isin.forEach { char -> append(if (char.isDigit()) char.toString() else (char - 'A' + 10).toString()) }
        }
        var sum = 0
        digits.reversed().forEachIndexed { index, char ->
            var value = char.digitToInt()
            if (index % 2 == 1) {
                value *= 2
                if (value > 9) value -= 9
            }
            sum += value
        }
        return sum % 10 == 0
    }
}
