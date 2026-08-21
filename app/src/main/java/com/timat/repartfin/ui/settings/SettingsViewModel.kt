package com.timat.repartfin.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.timat.repartfin.data.FinanceRepositoryContract
import com.timat.repartfin.data.local.FinancialProductEntity
import com.timat.repartfin.domain.AccountType
import com.timat.repartfin.domain.PriceState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class SettingsViewModel(
    private val repository: FinanceRepositoryContract,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observeAllProducts().collectLatest { products ->
                _uiState.update {
                    it.copy(
                        products = products,
                        allocationTotalBps = products.filter { product -> product.isActive }
                            .sumOf { product -> product.targetAllocationBps },
                    )
                }
            }
        }
    }

    fun edit(product: FinancialProductEntity) {
        _uiState.update {
            it.copy(
                form = ProductFormState(
                    editingProductId = product.id,
                    name = product.name,
                    accountType = product.account,
                    isin = product.isin,
                    targetPercent = (product.targetAllocationBps / 100.0).toString(),
                ),
                error = null,
            )
        }
    }

    fun clearForm() {
        _uiState.update { it.copy(form = ProductFormState(), error = null) }
    }

    fun updateName(value: String) = updateForm { copy(name = value) }
    fun updateIsin(value: String) = updateForm { copy(isin = value.uppercase()) }
    fun updateTargetPercent(value: String) = updateForm { copy(targetPercent = value) }
    fun updateAccountType(value: AccountType) = updateForm { copy(accountType = value) }

    fun save() {
        val form = _uiState.value.form
        val targetBps = form.targetPercent.replace(',', '.').toDoubleOrNull()
            ?.let { (it * 100).roundToInt() }
        when {
            form.name.isBlank() -> setError("Nom obligatoire.")
            form.isin.isBlank() -> setError("ISIN obligatoire.")
            targetBps == null || targetBps < 0 -> setError("Allocation cible invalide.")
            else -> viewModelScope.launch {
                val existing = _uiState.value.products.firstOrNull { it.id == form.editingProductId }
                val normalizedIsin = form.isin.trim().uppercase()
                val canReuseExistingPrice = existing?.isin == normalizedIsin
                val productToSave = FinancialProductEntity(
                    id = form.editingProductId ?: 0L,
                    name = form.name.trim(),
                    accountType = form.accountType.name,
                    isin = normalizedIsin,
                    targetAllocationBps = targetBps,
                    currentQuantity = existing?.currentQuantity ?: java.math.BigDecimal.ZERO,
                    yahooSymbol = existing?.yahooSymbol.takeIf { canReuseExistingPrice },
                    lastPriceCents = existing?.lastPriceCents.takeIf { canReuseExistingPrice },
                    lastPriceCurrency = existing?.lastPriceCurrency.takeIf { canReuseExistingPrice },
                    lastPriceFetchedAtMillis = existing?.lastPriceFetchedAtMillis.takeIf { canReuseExistingPrice },
                    isActive = true,
                )

                _uiState.update { it.copy(isRefreshing = true, error = null) }
                try {
                    val savedProductId = repository.saveProduct(productToSave)
                    val savedProduct = productToSave.copy(id = savedProductId)
                    val quote = repository.refreshPrice(savedProduct)
                    _uiState.update {
                        it.copy(
                            form = ProductFormState(),
                            isRefreshing = false,
                            error = if (quote.state != PriceState.Fresh || quote.priceCents == null) {
                                "Produit enregistré, mais aucun prix récent trouvé pour ${savedProduct.name}."
                            } else {
                                null
                            },
                        )
                    }
                } catch (_: Exception) {
                    _uiState.update {
                        it.copy(
                            isRefreshing = false,
                            error = "Impossible d'enregistrer ce produit. Vérifiez notamment que l'ISIN est unique.",
                        )
                    }
                }
            }
        }
    }

    fun remove(product: FinancialProductEntity) {
        viewModelScope.launch {
            repository.removeProduct(product)
        }
    }

    fun refreshPrice(product: FinancialProductEntity) {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, error = null) }
            val quote = repository.refreshPrice(product)
            _uiState.update {
                it.copy(
                    isRefreshing = false,
                    error = if (quote.state != PriceState.Fresh || quote.priceCents == null) {
                        "Aucun prix récent trouvé pour ${product.name} ; le prix enregistré est conservé."
                    } else {
                        null
                    },
                )
            }
        }
    }

    fun exportCsv() {
        viewModelScope.launch {
            _uiState.update { it.copy(error = null) }
            val csv = repository.exportCsv()
            _uiState.update { it.copy(csvExportContent = csv) }
        }
    }

    fun exportShared() {
        _uiState.update { it.copy(csvExportContent = null) }
    }

    fun exportFailed(message: String) {
        _uiState.update { it.copy(csvExportContent = null, error = message) }
    }

    private fun updateForm(block: ProductFormState.() -> ProductFormState) {
        _uiState.update { it.copy(form = it.form.block(), error = null) }
    }

    private fun setError(message: String) {
        _uiState.update { it.copy(error = message) }
    }

    class Factory(
        private val repository: FinanceRepositoryContract,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(repository) as T
        }
    }
}
