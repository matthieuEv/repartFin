package com.timat.repartfin.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.timat.repartfin.domain.AccountType
import com.timat.repartfin.domain.AllocationProduct
import java.math.BigDecimal

@Entity(
    tableName = "financial_products",
    indices = [Index(value = ["isin"], unique = true)],
)
data class FinancialProductEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val accountType: String,
    val isin: String,
    val targetAllocationBps: Int,
    val initialQuantity: BigDecimal,
    val yahooSymbol: String? = null,
    val lastPriceCents: Long? = null,
    val lastPriceCurrency: String? = null,
    val lastPriceFetchedAtMillis: Long? = null,
    val isActive: Boolean = true,
) {
    fun toAllocationProduct(): AllocationProduct? {
        val price = lastPriceCents ?: return null
        if (lastPriceCurrency != "EUR") return null
        return AllocationProduct(
            id = id,
            name = name,
            targetAllocationBps = targetAllocationBps,
            initialQuantity = initialQuantity,
            priceCents = price,
            accountType = account,
        )
    }

    val account: AccountType
        get() = AccountType.valueOf(accountType)
}
