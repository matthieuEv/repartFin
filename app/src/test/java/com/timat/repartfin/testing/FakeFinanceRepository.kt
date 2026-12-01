package com.timat.repartfin.testing

import com.timat.repartfin.data.FinanceRepositoryContract
import com.timat.repartfin.data.MonthOrderException
import com.timat.repartfin.data.SaveProductResult
import com.timat.repartfin.data.local.FinancialProductEntity
import com.timat.repartfin.data.local.MonthlyPlanEntity
import com.timat.repartfin.data.local.MonthlyPurchaseEntity
import com.timat.repartfin.domain.PriceQuote
import com.timat.repartfin.domain.PriceState
import com.timat.repartfin.domain.ValidatedPurchase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.math.BigDecimal

/**
 * In-memory [FinanceRepositoryContract] mirroring the rules of the Room-backed
 * [com.timat.repartfin.data.FinanceRepository] (month ordering, quantity deltas, draft protection).
 */
class FakeFinanceRepository(
    initialProducts: List<FinancialProductEntity> = emptyList(),
    initialPlans: List<MonthlyPlanEntity> = emptyList(),
    initialPurchases: List<MonthlyPurchaseEntity> = emptyList(),
    private val clockMillis: () -> Long = { 0L },
) : FinanceRepositoryContract {
    val products = MutableStateFlow(initialProducts)
    val plans = MutableStateFlow(initialPlans)
    val purchases = MutableStateFlow(initialPurchases)
    val refreshRequests = mutableListOf<Long>()
    var csvContent: String = ""

    private var nextProductId = (initialProducts.maxOfOrNull { it.id } ?: 0L) + 1L
    private var nextPurchaseId = (initialPurchases.maxOfOrNull { it.id } ?: 0L) + 1L

    override fun observeAllProducts(): Flow<List<FinancialProductEntity>> = products

    override fun observeActiveProducts(): Flow<List<FinancialProductEntity>> =
        products.map { list -> list.filter { it.isActive } }

    override fun observeValidatedPlans(): Flow<List<MonthlyPlanEntity>> =
        plans.map { list -> list.filter { it.isValidated }.sortedByDescending { it.month } }

    override suspend fun getPlan(month: String): MonthlyPlanEntity? =
        plans.value.firstOrNull { it.month == month }

    override suspend fun getLastValidatedMonth(): String? = lastValidatedPlan()?.month

    override suspend fun getPreviousDcaAmountBefore(month: String): Long? =
        plans.value.filter { it.month < month }.maxByOrNull { it.month }?.dcaAmountCents

    override suspend fun getCarryoverCashBefore(month: String): Long =
        plans.value
            .filter { it.isValidated && it.month < month }
            .maxByOrNull { it.month }
            ?.cashRemainingCents
            ?: 0L

    override suspend fun getValidatedPurchasesBefore(month: String): List<ValidatedPurchase> =
        purchases.value
            .filter { it.month < month }
            .map { ValidatedPurchase(productId = it.productId, quantity = it.quantity) }

    override suspend fun getPurchasesForMonth(month: String): List<MonthlyPurchaseEntity> =
        purchases.value.filter { it.month == month }.sortedBy { it.id }

    override suspend fun getAllPurchases(): List<MonthlyPurchaseEntity> = purchases.value

    override suspend fun saveDraftDca(month: String, dcaAmountCents: Long) {
        if (getPlan(month)?.isValidated == true) return
        upsertPlan(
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
        val sameIsin = products.value.firstOrNull { it.isin == normalized.isin }
        if (sameIsin != null && sameIsin.id != normalized.id) {
            return SaveProductResult.DuplicateIsin(sameIsin.name)
        }
        val saved = if (normalized.id == 0L) normalized.copy(id = nextProductId++) else normalized
        products.value = products.value.filterNot { it.id == saved.id } + saved
        return SaveProductResult.Saved(saved.id)
    }

    override suspend fun removeProduct(product: FinancialProductEntity) {
        val hasPurchases = purchases.value.any { it.productId == product.id }
        products.value = if (hasPurchases) {
            products.value.map { if (it.id == product.id) it.copy(isActive = false) else it }
        } else {
            products.value.filterNot { it.id == product.id }
        }
    }

    override suspend fun restoreProduct(productId: Long) {
        products.value = products.value.map { if (it.id == productId) it.copy(isActive = true) else it }
    }

    override suspend fun updateCurrentQuantity(productId: Long, quantity: BigDecimal) {
        setQuantity(productId, quantity.coerceAtLeast(BigDecimal.ZERO))
    }

    override suspend fun refreshPrice(product: FinancialProductEntity): PriceQuote {
        refreshRequests += product.id
        return PriceQuote(
            priceCents = product.lastPriceCents,
            currency = "EUR",
            symbol = product.yahooSymbol,
            fetchedAtMillis = product.lastPriceFetchedAtMillis,
            state = PriceState.Fresh,
        )
    }

    override suspend fun exportCsv(): String = csvContent

    override suspend fun syncCurrentQuantities(
        quantitiesByProductId: Map<Long, BigDecimal>,
        accountTypesByProductId: Map<Long, String>,
    ) {
        quantitiesByProductId.forEach { (productId, quantity) ->
            setQuantity(productId, quantity.coerceAtLeast(BigDecimal.ZERO))
        }
        accountTypesByProductId.forEach { (productId, accountType) ->
            products.value = products.value.map { if (it.id == productId) it.copy(accountType = accountType) else it }
        }
    }

    override suspend fun validateMonth(
        month: String,
        dcaAmountCents: Long,
        cashRemainingCents: Long,
        purchases: List<MonthlyPurchaseEntity>,
    ) {
        val lastValidated = lastValidatedPlan()?.month
        if (lastValidated != null && month < lastValidated) {
            throw MonthOrderException(
                "Impossible de valider un mois antérieur au dernier mois validé ($lastValidated).",
            )
        }
        val previous = getPurchasesForMonth(month)
        upsertPlan(
            MonthlyPlanEntity(
                month = month,
                dcaAmountCents = dcaAmountCents,
                cashRemainingCents = cashRemainingCents,
                isValidated = true,
                validatedAtMillis = clockMillis(),
            ),
        )
        this.purchases.value = this.purchases.value.filterNot { it.month == month } +
            purchases.map { it.copy(id = nextPurchaseId++, month = month) }
        applyPurchaseDelta(previous, purchases)
    }

    override suspend fun unvalidateMonth(month: String) {
        val lastValidated = lastValidatedPlan()
        if (lastValidated?.month != month) {
            throw MonthOrderException("Seul le dernier mois validé peut être rouvert.")
        }
        val previous = getPurchasesForMonth(month)
        purchases.value = purchases.value.filterNot { it.month == month }
        applyPurchaseDelta(previous, emptyList())
        upsertPlan(
            lastValidated.copy(
                cashRemainingCents = 0L,
                isValidated = false,
                validatedAtMillis = null,
            ),
        )
    }

    private fun lastValidatedPlan(): MonthlyPlanEntity? =
        plans.value.filter { it.isValidated }.maxByOrNull { it.month }

    private fun upsertPlan(plan: MonthlyPlanEntity) {
        plans.value = plans.value.filterNot { it.month == plan.month } + plan
    }

    private fun setQuantity(productId: Long, quantity: BigDecimal) {
        products.value = products.value.map {
            if (it.id == productId) it.copy(currentQuantity = quantity) else it
        }
    }

    private fun applyPurchaseDelta(
        previous: List<MonthlyPurchaseEntity>,
        new: List<MonthlyPurchaseEntity>,
    ) {
        val previousByProduct = previous.groupQuantityByProduct()
        val newByProduct = new.groupQuantityByProduct()
        (previousByProduct.keys + newByProduct.keys).forEach { productId ->
            val product = products.value.firstOrNull { it.id == productId } ?: return@forEach
            val delta = (newByProduct[productId] ?: BigDecimal.ZERO) -
                (previousByProduct[productId] ?: BigDecimal.ZERO)
            setQuantity(productId, (product.currentQuantity + delta).coerceAtLeast(BigDecimal.ZERO))
        }
    }

    private fun List<MonthlyPurchaseEntity>.groupQuantityByProduct(): Map<Long, BigDecimal> =
        groupBy { it.productId }.mapValues { (_, items) ->
            items.fold(BigDecimal.ZERO) { total, item -> total + item.quantity }
        }
}
