package com.timat.repartfin.data

import androidx.room.withTransaction
import com.timat.repartfin.data.local.AppDatabase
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

sealed interface SaveProductResult {
    data class Saved(val productId: Long) : SaveProductResult
    data class DuplicateIsin(val existingName: String) : SaveProductResult
}

class MonthOrderException(message: String) : IllegalStateException(message)

interface FinanceRepositoryContract {
    fun observeAllProducts(): Flow<List<FinancialProductEntity>>
    fun observeActiveProducts(): Flow<List<FinancialProductEntity>>
    fun observeValidatedPlans(): Flow<List<MonthlyPlanEntity>>
    suspend fun getPlan(month: String): MonthlyPlanEntity?
    suspend fun getLastValidatedMonth(): String?
    suspend fun getPreviousDcaAmountBefore(month: String): Long?
    suspend fun getCarryoverCashBefore(month: String): Long
    suspend fun getValidatedPurchasesBefore(month: String): List<ValidatedPurchase>
    suspend fun getPurchasesForMonth(month: String): List<MonthlyPurchaseEntity>
    suspend fun getAllPurchases(): List<MonthlyPurchaseEntity>
    suspend fun saveDraftDca(month: String, dcaAmountCents: Long)
    suspend fun saveProduct(product: FinancialProductEntity): SaveProductResult
    suspend fun removeProduct(product: FinancialProductEntity)
    suspend fun restoreProduct(productId: Long)
    suspend fun updateCurrentQuantity(productId: Long, quantity: BigDecimal)
    suspend fun refreshPrice(product: FinancialProductEntity): PriceQuote
    suspend fun exportCsv(): String
    suspend fun syncCurrentQuantities(
        quantitiesByProductId: Map<Long, BigDecimal>,
        accountTypesByProductId: Map<Long, String> = emptyMap(),
    )
    suspend fun validateMonth(
        month: String,
        dcaAmountCents: Long,
        cashRemainingCents: Long,
        purchases: List<MonthlyPurchaseEntity>,
    )
    suspend fun unvalidateMonth(month: String)
}

class FinanceRepository(
    private val database: AppDatabase? = null,
    private val productDao: FinancialProductDao,
    private val planDao: MonthlyPlanDao,
    private val purchaseDao: MonthlyPurchaseDao,
    private val priceProvider: PriceProvider,
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
) : FinanceRepositoryContract {
    override fun observeAllProducts(): Flow<List<FinancialProductEntity>> = productDao.observeAll()

    override fun observeActiveProducts(): Flow<List<FinancialProductEntity>> = productDao.observeActive()

    override fun observeValidatedPlans(): Flow<List<MonthlyPlanEntity>> = planDao.observeValidated()

    override suspend fun getPlan(month: String): MonthlyPlanEntity? = planDao.get(month)

    override suspend fun getLastValidatedMonth(): String? = planDao.getLastValidated()?.month

    override suspend fun getPreviousDcaAmountBefore(month: String): Long? {
        return planDao.getLastBefore(month)?.dcaAmountCents
    }

    override suspend fun getCarryoverCashBefore(month: String): Long {
        return planDao.getLastValidatedBefore(month)?.cashRemainingCents ?: 0L
    }

    override suspend fun getValidatedPurchasesBefore(month: String): List<ValidatedPurchase> {
        return purchaseDao.getBeforeMonth(month).map {
            ValidatedPurchase(productId = it.productId, quantity = it.quantity)
        }
    }

    override suspend fun getPurchasesForMonth(month: String): List<MonthlyPurchaseEntity> {
        return purchaseDao.getForMonth(month)
    }

    override suspend fun getAllPurchases(): List<MonthlyPurchaseEntity> = purchaseDao.getAll()

    override suspend fun saveDraftDca(month: String, dcaAmountCents: Long) {
        val existing = planDao.get(month)
        if (existing?.isValidated == true) return
        planDao.upsert(
            MonthlyPlanEntity(
                month = month,
                dcaAmountCents = dcaAmountCents,
                cashRemainingCents = 0L,
                isValidated = false,
            ),
        )
    }

    override suspend fun saveProduct(product: FinancialProductEntity): SaveProductResult {
        val normalized = product.copy(
            name = product.name.trim(),
            isin = product.isin.trim().uppercase(),
        )
        val sameIsin = productDao.getByIsin(normalized.isin)
        if (sameIsin != null && sameIsin.id != normalized.id) {
            return SaveProductResult.DuplicateIsin(sameIsin.name)
        }
        val rowId = productDao.upsert(normalized)
        return SaveProductResult.Saved(if (normalized.id != 0L) normalized.id else rowId)
    }

    override suspend fun removeProduct(product: FinancialProductEntity) {
        if (purchaseDao.countForProduct(product.id) > 0) {
            productDao.deactivate(product.id)
        } else {
            productDao.delete(product.id)
        }
    }

    override suspend fun restoreProduct(productId: Long) {
        productDao.reactivate(productId)
    }

    override suspend fun updateCurrentQuantity(productId: Long, quantity: BigDecimal) {
        productDao.updateCurrentQuantity(productId, quantity.coerceAtLeast(BigDecimal.ZERO))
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

    override suspend fun syncCurrentQuantities(
        quantitiesByProductId: Map<Long, BigDecimal>,
        accountTypesByProductId: Map<Long, String>,
    ) {
        inTransaction {
            quantitiesByProductId.forEach { (productId, quantity) ->
                productDao.updateCurrentQuantity(productId, quantity.coerceAtLeast(BigDecimal.ZERO))
            }
            accountTypesByProductId.forEach { (productId, accountType) ->
                productDao.updateAccountType(productId, accountType)
            }
        }
    }

    /**
     * Saves what was really bought for [month]. Only the month after the last validated one,
     * or the last validated month itself (correction), can be written: older months would
     * break the cash carry-over chain.
     */
    override suspend fun validateMonth(
        month: String,
        dcaAmountCents: Long,
        cashRemainingCents: Long,
        purchases: List<MonthlyPurchaseEntity>,
    ) {
        inTransaction {
            val lastValidated = planDao.getLastValidated()?.month
            if (lastValidated != null && month < lastValidated) {
                throw MonthOrderException(
                    "Impossible de valider un mois antérieur au dernier mois validé ($lastValidated).",
                )
            }
            val previousPurchases = purchaseDao.getForMonth(month)
            planDao.upsert(
                MonthlyPlanEntity(
                    month = month,
                    dcaAmountCents = dcaAmountCents,
                    cashRemainingCents = cashRemainingCents,
                    isValidated = true,
                    validatedAtMillis = clockMillis(),
                ),
            )
            purchaseDao.replaceForMonth(month, purchases)
            applyPurchaseDelta(previousPurchases, purchases)
        }
    }

    override suspend fun unvalidateMonth(month: String) {
        inTransaction {
            val lastValidated = planDao.getLastValidated()
            if (lastValidated?.month != month) {
                throw MonthOrderException("Seul le dernier mois validé peut être rouvert.")
            }
            val previousPurchases = purchaseDao.getForMonth(month)
            purchaseDao.deleteForMonth(month)
            applyPurchaseDelta(previousPurchases, emptyList())
            planDao.upsert(
                lastValidated.copy(
                    cashRemainingCents = 0L,
                    isValidated = false,
                    validatedAtMillis = null,
                ),
            )
        }
    }

    private suspend fun inTransaction(block: suspend () -> Unit) {
        if (database != null) {
            database.withTransaction { block() }
        } else {
            block()
        }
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
