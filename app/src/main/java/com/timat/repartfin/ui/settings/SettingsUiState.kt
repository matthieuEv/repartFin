package com.timat.repartfin.ui.settings

import com.timat.repartfin.data.local.FinancialProductEntity
import com.timat.repartfin.domain.AccountType

data class SettingsUiState(
    val products: List<FinancialProductEntity> = emptyList(),
    val form: ProductFormState = ProductFormState(),
    val allocationTotalBps: Int = 0,
    val isRefreshing: Boolean = false,
    val csvExportContent: String? = null,
    val error: String? = null,
)

data class ProductFormState(
    val editingProductId: Long? = null,
    val name: String = "",
    val accountType: AccountType = AccountType.PEA,
    val isin: String = "",
    val targetPercent: String = "",
    val initialQuantity: String = "",
)
