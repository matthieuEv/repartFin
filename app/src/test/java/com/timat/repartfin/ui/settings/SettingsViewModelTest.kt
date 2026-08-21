package com.timat.repartfin.ui.settings

import com.timat.repartfin.MainDispatcherRule
import com.timat.repartfin.data.FinanceRepositoryContract
import com.timat.repartfin.data.local.FinancialProductEntity
import com.timat.repartfin.data.local.MonthlyPlanEntity
import com.timat.repartfin.data.local.MonthlyPurchaseEntity
import com.timat.repartfin.domain.PriceQuote
import com.timat.repartfin.domain.PriceState
import com.timat.repartfin.domain.ValidatedPurchase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun saveProductRefreshesPriceImmediately() = runTest {
        val repository = FakeSettingsRepository()
        val viewModel = SettingsViewModel(repository)

        viewModel.updateName("ETF Monde")
        viewModel.updateIsin("fr0013412020")
        viewModel.updateTargetPercent("100")
        viewModel.save()
        advanceUntilIdle()

        assertEquals(listOf(1L), repository.refreshRequests)
        assertEquals(BigDecimal.ZERO, repository.products.value.single().currentQuantity)
        assertEquals(12_345L, repository.products.value.single().lastPriceCents)
        assertEquals("EUR", repository.products.value.single().lastPriceCurrency)
        assertNull(viewModel.uiState.value.error)
    }

    @Test
    fun editingWithNewIsinDoesNotReusePreviousPriceBeforeRefresh() = runTest {
        val existing = product(
            id = 7L,
            isin = "FR0000000001",
            priceCents = 9_999L,
            symbol = "OLD.PA",
        )
        val repository = FakeSettingsRepository(initialProducts = listOf(existing))
        val viewModel = SettingsViewModel(repository)

        viewModel.edit(existing)
        viewModel.updateIsin("FR0000000002")
        viewModel.save()
        advanceUntilIdle()

        assertNull(repository.savedProducts.single().yahooSymbol)
        assertNull(repository.savedProducts.single().lastPriceCents)
        assertEquals(listOf(7L), repository.refreshRequests)
    }

    @Test
    fun saveKeepsThePriceWarningVisible() = runTest {
        val repository = FakeSettingsRepository(
            refreshQuote = PriceQuote(
                priceCents = null,
                currency = "EUR",
                symbol = null,
                fetchedAtMillis = null,
                state = PriceState.Unavailable,
            ),
        )
        val viewModel = SettingsViewModel(repository)

        viewModel.updateName("ETF introuvable")
        viewModel.updateIsin("FR0000000001")
        viewModel.updateTargetPercent("100")
        viewModel.save()
        advanceUntilIdle()

        assertNotNull(viewModel.uiState.value.error)
        assertEquals(ProductFormState(), viewModel.uiState.value.form)
    }

    private fun product(
        id: Long,
        isin: String,
        priceCents: Long?,
        symbol: String?,
    ): FinancialProductEntity {
        return FinancialProductEntity(
            id = id,
            name = "Product $id",
            accountType = "PEA",
            isin = isin,
            targetAllocationBps = 10_000,
            currentQuantity = BigDecimal.ZERO,
            yahooSymbol = symbol,
            lastPriceCents = priceCents,
            lastPriceCurrency = "EUR",
            lastPriceFetchedAtMillis = 1L,
        )
    }
}

private class FakeSettingsRepository(
    initialProducts: List<FinancialProductEntity> = emptyList(),
    private val refreshQuote: PriceQuote = PriceQuote(
        priceCents = 12_345L,
        currency = "EUR",
        symbol = "AUTO.PA",
        fetchedAtMillis = 2L,
        state = PriceState.Fresh,
    ),
) : FinanceRepositoryContract {
    val products = MutableStateFlow(initialProducts)
    val savedProducts = mutableListOf<FinancialProductEntity>()
    val refreshRequests = mutableListOf<Long>()
    private var nextId = 1L

    override fun observeAllProducts(): Flow<List<FinancialProductEntity>> = products

    override fun observeActiveProducts(): Flow<List<FinancialProductEntity>> = products

    override suspend fun saveProduct(product: FinancialProductEntity): Long {
        val saved = product.copy(id = product.id.takeIf { it != 0L } ?: nextId++)
        savedProducts += saved
        products.value = products.value
            .filterNot { it.id == saved.id }
            .plus(saved)
        return saved.id
    }

    override suspend fun refreshPrice(product: FinancialProductEntity): PriceQuote {
        refreshRequests += product.id
        val quote = refreshQuote
        products.value = products.value.map {
            if (it.id == product.id) {
                it.copy(
                    yahooSymbol = quote.symbol,
                    lastPriceCents = quote.priceCents,
                    lastPriceCurrency = quote.currency,
                    lastPriceFetchedAtMillis = quote.fetchedAtMillis,
                )
            } else {
                it
            }
        }
        return quote
    }

    override suspend fun getPlan(month: String): MonthlyPlanEntity? = null
    override suspend fun getLastValidatedMonth(): String? = null
    override suspend fun getPreviousDcaAmountBefore(month: String): Long? = null
    override suspend fun getCarryoverCashBefore(month: String): Long = 0L
    override suspend fun getValidatedPurchasesBefore(month: String): List<ValidatedPurchase> = emptyList()
    override suspend fun removeProduct(product: FinancialProductEntity) = Unit
    override suspend fun exportCsv(): String = ""
    override suspend fun syncCurrentQuantities(quantitiesByProductId: Map<Long, BigDecimal>) = Unit
    override suspend fun validateMonth(
        month: String,
        dcaAmountCents: Long,
        cashRemainingCents: Long,
        purchases: List<MonthlyPurchaseEntity>,
    ) = Unit
}
