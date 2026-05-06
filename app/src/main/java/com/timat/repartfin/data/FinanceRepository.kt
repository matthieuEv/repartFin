package com.timat.repartfin.data

import com.timat.repartfin.data.local.FinancialProductDao
import com.timat.repartfin.data.local.FinancialProductEntity
import com.timat.repartfin.data.local.MonthlyPlanDao
import com.timat.repartfin.data.local.MonthlyPlanEntity
import com.timat.repartfin.data.local.MonthlyPurchaseDao
import com.timat.repartfin.data.local.MonthlyPurchaseEntity
import com.timat.repartfin.domain.PriceProvider
import com.timat.repartfin.domain.PriceQuote
import com.timat.repartfin.domain.ValidatedPurchase
import kotlinx.coroutines.flow.Flow

interface FinanceRepositoryContract {
    fun observeAllProducts(): Flow<List<FinancialProductEntity>>
    fun observeActiveProducts(): Flow<List<FinancialProductEntity>>
    suspend fun getPlan(month: String): MonthlyPlanEntity?
    suspend fun getValidatedPurchasesBefore(month: String): List<ValidatedPurchase>
    suspend fun saveProduct(product: FinancialProductEntity): Long
    suspend fun removeProduct(product: FinancialProductEntity)
    suspend fun refreshPrice(product: FinancialProductEntity): PriceQuote
    suspend fun validateMonth(
        month: String,
        dcaAmountCents: Long,
        purchases: List<MonthlyPurchaseEntity>,
    )
}

class FinanceRepository(
    private val productDao: FinancialProductDao,
    private val planDao: MonthlyPlanDao,
    private val purchaseDao: MonthlyPurchaseDao,
    private val priceProvider: PriceProvider,
) : FinanceRepositoryContract {
    override fun observeAllProducts(): Flow<List<FinancialProductEntity>> = productDao.observeAll()

    override fun observeActiveProducts(): Flow<List<FinancialProductEntity>> = productDao.observeActive()

    override suspend fun getPlan(month: String): MonthlyPlanEntity? = planDao.get(month)

    override suspend fun getValidatedPurchasesBefore(month: String): List<ValidatedPurchase> {
        return purchaseDao.getBeforeMonth(month).map {
            ValidatedPurchase(productId = it.productId, quantity = it.quantity)
        }
    }

    override suspend fun saveProduct(product: FinancialProductEntity): Long {
        return productDao.upsert(product.copy(isin = product.isin.trim().uppercase()))
    }

    override suspend fun removeProduct(product: FinancialProductEntity) {
        if (purchaseDao.countForProduct(product.id) > 0) {
            productDao.deactivate(product.id)
        } else {
            productDao.delete(product.id)
        }
    }

    override suspend fun refreshPrice(product: FinancialProductEntity): PriceQuote {
        val quote = priceProvider.getLatestPrice(product.isin)
        productDao.updatePrice(
            id = product.id,
            symbol = quote.symbol ?: product.yahooSymbol,
            priceCents = quote.priceCents ?: product.lastPriceCents,
            currency = quote.currency.ifBlank { product.lastPriceCurrency },
            fetchedAtMillis = quote.fetchedAtMillis ?: product.lastPriceFetchedAtMillis,
        )
        return quote
    }

    override suspend fun validateMonth(
        month: String,
        dcaAmountCents: Long,
        purchases: List<MonthlyPurchaseEntity>,
    ) {
        planDao.upsert(
            MonthlyPlanEntity(
                month = month,
                dcaAmountCents = dcaAmountCents,
                isValidated = true,
            ),
        )
        purchaseDao.replaceForMonth(month, purchases)
    }
}
