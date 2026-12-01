package com.timat.repartfin.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.timat.repartfin.PreferencesContract
import com.timat.repartfin.data.FinanceRepositoryContract
import com.timat.repartfin.domain.MoneyFormatter
import com.timat.repartfin.ui.month.parsePercentToBps
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val safetyMarginText: String = "",
    val safetyMarginError: String? = null,
    val csvExportContent: String? = null,
    val message: String? = null,
)

class SettingsViewModel(
    private val repository: FinanceRepositoryContract,
    private val preferences: PreferencesContract,
) : ViewModel() {
    private val _uiState = MutableStateFlow(
        SettingsUiState(safetyMarginText = MoneyFormatter.formatBpsInput(preferences.safetyMarginBps.value)),
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    fun setSafetyMargin(value: String) {
        val bps = parsePercentToBps(value)
        val error = when {
            bps == null -> "Entre 0 et 20 %."
            bps > MAX_MARGIN_BPS -> "20 % maximum."
            else -> null
        }
        _uiState.update { it.copy(safetyMarginText = value, safetyMarginError = error) }
        if (error == null && bps != null) preferences.setSafetyMarginBps(bps)
    }

    fun exportCsv() {
        viewModelScope.launch {
            val csv = repository.exportCsv()
            _uiState.update { it.copy(csvExportContent = csv) }
        }
    }

    fun exportShared() {
        _uiState.update { it.copy(csvExportContent = null) }
    }

    fun exportFailed(message: String) {
        _uiState.update { it.copy(csvExportContent = null, message = message) }
    }

    fun messageShown() {
        _uiState.update { it.copy(message = null) }
    }

    class Factory(
        private val repository: FinanceRepositoryContract,
        private val preferences: PreferencesContract,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            SettingsViewModel(repository, preferences) as T
    }

    private companion object {
        const val MAX_MARGIN_BPS = 2_000
    }
}
