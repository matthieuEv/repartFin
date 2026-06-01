package com.timat.repartfin.data

import com.timat.repartfin.data.local.FinancialProductDao
import com.timat.repartfin.data.local.FinancialProductEntity
import com.timat.repartfin.data.local.MonthlyPlanDao
import com.timat.repartfin.data.local.MonthlyPlanEntity
import com.timat.repartfin.data.local.MonthlyPurchaseDao
import com.timat.repartfin.data.local.MonthlyPurchaseEntity
import com.timat.repartfin.domain.AccountType
import com.timat.repartfin.domain.PriceProvider
import com.timat.repartfin.domain.PriceQuote
import com.timat.repartfin.domain.ValidatedPurchase
import kotlinx.coroutines.flow.Flow
import java.math.BigDecimal

interface FinanceRepositoryContract {
    fun observeAllProducts(): Flow<List<FinancialProductEntity>>
    fun observeActiveProducts(): Flow<List<FinancialProductEntity>>
    suspend fun getPlan(month: String): MonthlyPlanEntity?
    suspend fun getLastValidatedMonth(): String?
    suspend fun getPreviousDcaAmountBefore(month: String): Long?
    suspend fun getCarryoverCashBefore(month: String): Long
    suspend fun getValidatedPurchasesBefore(month: String): List<ValidatedPurchase>
    suspend fun saveProduct(product: FinancialProductEntity): Long
    suspend fun removeProduct(product: FinancialProductEntity)
    suspend fun refreshPrice(product: FinancialProductEntity): PriceQuote
    suspend fun exportCsv(): String
    suspend fun syncCurrentQuantities(quantitiesByProductId: Map<Long, BigDecimal>)
    suspend fun validateMonth(
        month: String,
        dcaAmountCents: Long,
        cashRemainingCents: Long,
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

    override suspend fun getLastValidatedMonth(): String? = planDao.getLastValidated()?.month

    override suspend fun getPreviousDcaAmountBefore(month: String): Long? {
        return planDao.getLastValidatedBefore(month)?.dcaAmountCents
    }

    override suspend fun getCarryoverCashBefore(month: String): Long {
        return planDao.getLastValidatedBefore(month)?.cashRemainingCents ?: 0L
    }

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

    suspend fun seedDebugProductsIfEmpty() {
        if (productDao.countAll() == 0) {
            debugProducts.forEach { productDao.upsert(it) }
        }

        productDao.getActiveWithoutEuroPrice().forEach { product ->
            refreshPrice(product)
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


    override suspend fun exportCsv(): String {
        return CsvExporter.export(
            products = productDao.getAll(),
            plans = planDao.getAll(),
            purchases = purchaseDao.getAll(),
        )
    }

    override suspend fun syncCurrentQuantities(quantitiesByProductId: Map<Long, BigDecimal>) {
        quantitiesByProductId.forEach { (productId, quantity) ->
            productDao.updateCurrentQuantity(productId, quantity.coerceAtLeast(BigDecimal.ZERO))
        }
    }

    override suspend fun validateMonth(
        month: String,
        dcaAmountCents: Long,
        cashRemainingCents: Long,
        purchases: List<MonthlyPurchaseEntity>,
    ) {
        val previousPurchases = purchaseDao.getForMonth(month)
        planDao.upsert(
            MonthlyPlanEntity(
                month = month,
                dcaAmountCents = dcaAmountCents,
                cashRemainingCents = cashRemainingCents,
                isValidated = true,
            ),
        )
        purchaseDao.replaceForMonth(month, purchases)
        applyPurchaseDelta(previousPurchases, purchases)
    }

    private suspend fun applyPurchaseDelta(
        previousPurchases: List<MonthlyPurchaseEntity>,
        newPurchases: List<MonthlyPurchaseEntity>,
    ) {
        val previousByProduct = previousPurchases.groupQuantityByProduct()
        val newByProduct = newPurchases.groupQuantityByProduct()
        (previousByProduct.keys + newByProduct.keys).forEach { productId ->
            val product = productDao.getById(productId) ?: return@forEach
            val delta = (newByProduct[productId] ?: BigDecimal.ZERO) -
                (previousByProduct[productId] ?: BigDecimal.ZERO)
            productDao.updateCurrentQuantity(
                id = productId,
                quantity = (product.currentQuantity + delta).coerceAtLeast(BigDecimal.ZERO),
            )
        }
    }

    private fun List<MonthlyPurchaseEntity>.groupQuantityByProduct(): Map<Long, BigDecimal> {
        return groupBy { it.productId }
            .mapValues { (_, purchases) ->
                purchases.fold(BigDecimal.ZERO) { total, purchase -> total + purchase.quantity }
            }
    }

    private companion object {

        private val debugProducts = listOf(
            debugProduct("EXEMPLE", "FR001400U5Q4", 6_000),
            debugProduct("EXEMPLE_1", "FR0014010HV4", 1_000),
            debugProduct("EXEMPLE_2", "FR0013412020", 1_000),
            debugProduct("EXEMPLE_3", "LU1681038672", 1_000),
            debugProduct("EXEMPLE_4", "IE00BL25JP72", 1_000),
        )

        private fun debugProduct(
            name: String,
            isin: String,
            targetAllocationBps: Int,
        ) = FinancialProductEntity(
            name = name,
            accountType = AccountType.PEA.name,
            isin = isin,
            targetAllocationBps = targetAllocationBps,
            currentQuantity = BigDecimal.ZERO,
        )
    }
}
