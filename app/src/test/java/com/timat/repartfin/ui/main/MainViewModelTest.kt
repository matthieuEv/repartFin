package com.timat.repartfin.ui.main

import com.timat.repartfin.MainDispatcherRule
import com.timat.repartfin.data.FinanceRepositoryContract
import com.timat.repartfin.data.local.FinancialProductEntity
import com.timat.repartfin.data.local.MonthlyPlanEntity
import com.timat.repartfin.data.local.MonthlyPurchaseEntity
import com.timat.repartfin.domain.PriceQuote
import com.timat.repartfin.domain.PriceState
import com.timat.repartfin.domain.ValidatedPurchase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import java.time.YearMonth

class MainViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun changingMonthUpdatesState() = runTest {
        val viewModel = MainViewModel(FakeRepository())

        val initialMonth = viewModel.uiState.value.month
        viewModel.nextMonth()

        assertEquals(initialMonth.plusMonths(1), viewModel.uiState.value.month)
    }

    @Test
    fun validationStoresPurchasesAndAdvancesMonth() = runTest {
        val repository = FakeRepository(
            initialProducts = listOf(
                product(id = 1, targetBps = 10_000, priceCents = 1_000),
            ),
        )
        val viewModel = MainViewModel(repository)
        viewModel.setDcaText("10")

        val validatedMonth = viewModel.uiState.value.month
        viewModel.validateMonth()

        assertEquals(validatedMonth.plusMonths(1), viewModel.uiState.value.month)
        assertNotNull(repository.validatedPlans[validatedMonth.toString()])
        assertEquals(1L, repository.savedPurchases.single().quantity)
        assertEquals(1_000L, repository.savedPurchases.single().priceCents)
    }

    @Test
    fun cachedPriceFallbackBecomesUsableForCalculation() = runTest {
        val repository = FakeRepository(
            initialProducts = listOf(
                product(id = 1, targetBps = 10_000, priceCents = null),
            ),
            refreshQuote = PriceQuote(
                priceCents = 1_000,
                currency = "EUR",
                symbol = "ABC.PA",
                fetchedAtMillis = 1L,
                state = PriceState.Cached,
            ),
        )
        val viewModel = MainViewModel(repository)
        viewModel.setDcaText("10")

        viewModel.refreshPrices()

        assertEquals(null, viewModel.uiState.value.error)
        assertEquals(1L, viewModel.uiState.value.rows.single().proposedQuantity)
    }

    @Test
    fun nonEuroPriceBlocksValidation() = runTest {
        val viewModel = MainViewModel(
            FakeRepository(
                initialProducts = listOf(
                    product(id = 1, targetBps = 10_000, priceCents = 1_000, currency = "USD"),
                ),
                refreshQuote = PriceQuote(
                    priceCents = 1_000,
                    currency = "USD",
                    symbol = "ABC",
                    fetchedAtMillis = 1L,
                    state = PriceState.Fresh,
                ),
            ),
        )
        viewModel.setDcaText("10")

        viewModel.validateMonth()

        assertNotNull(viewModel.uiState.value.error)
    }

    @Test
    fun carryoverCashIsIncludedInAvailableBudget() = runTest {
        val repository = FakeRepository(
            initialProducts = listOf(
                product(id = 1, targetBps = 10_000, priceCents = 1_500),
            ),
        )
        val previousMonth = YearMonth.now().minusMonths(1).toString()
        repository.validatedPlans[previousMonth] = MonthlyPlanEntity(
            month = previousMonth,
            dcaAmountCents = 1_000,
            cashRemainingCents = 500,
            isValidated = true,
        )

        val viewModel = MainViewModel(repository)
        viewModel.setDcaText("10")

        assertEquals(500L, viewModel.uiState.value.previousCashCents)
        assertEquals(1_500L, viewModel.uiState.value.availableBudgetCents)
        assertEquals(1L, viewModel.uiState.value.rows.single().proposedQuantity)
    }



    @Test
    fun dcaAmountDefaultsToPreviousValidatedMonth() = runTest {
        val repository = FakeRepository(
            initialProducts = listOf(
                product(id = 1, targetBps = 10_000, priceCents = 1_000),
            ),
        )
        val previousMonth = YearMonth.now().minusMonths(1).toString()
        repository.validatedPlans[previousMonth] = MonthlyPlanEntity(
            month = previousMonth,
            dcaAmountCents = 30_000,
            cashRemainingCents = 250,
            isValidated = true,
        )

        val viewModel = MainViewModel(repository)

        assertEquals("300,00", viewModel.uiState.value.dcaText)
        assertEquals(250L, viewModel.uiState.value.previousCashCents)
    }

    private fun product(
        id: Long,
        targetBps: Int,
        priceCents: Long?,
        currency: String? = "EUR",
    ): FinancialProductEntity {
        return FinancialProductEntity(
            id = id,
            name = "Product $id",
            accountType = "PEA",
            isin = "FR000000000$id",
            targetAllocationBps = targetBps,
            initialQuantity = 0,
            lastPriceCents = priceCents,
            lastPriceCurrency = currency,
        )
    }
}

private class FakeRepository(
    initialProducts: List<FinancialProductEntity> = emptyList(),
    private val refreshQuote: PriceQuote = PriceQuote(
        priceCents = 1_000,
        currency = "EUR",
        symbol = "ABC.PA",
        fetchedAtMillis = 1L,
        state = PriceState.Fresh,
    ),
) : FinanceRepositoryContract {
    private val productsFlow = MutableStateFlow(initialProducts)
    val validatedPlans = mutableMapOf<String, MonthlyPlanEntity>()
    val savedPurchases = mutableListOf<MonthlyPurchaseEntity>()
    val refreshRequests = mutableListOf<Long>()

    override fun observeAllProducts(): Flow<List<FinancialProductEntity>> = productsFlow

    override fun observeActiveProducts(): Flow<List<FinancialProductEntity>> = productsFlow

    override suspend fun getPlan(month: String): MonthlyPlanEntity? = validatedPlans[month]

    override suspend fun getPreviousDcaAmountBefore(month: String): Long? {
        return validatedPlans.values
            .filter { it.month < month && it.isValidated }
            .maxByOrNull { it.month }
            ?.dcaAmountCents
    }

    override suspend fun getCarryoverCashBefore(month: String): Long {
        return validatedPlans.values
            .filter { it.month < month && it.isValidated }
            .maxByOrNull { it.month }
            ?.cashRemainingCents ?: 0L
    }

    override suspend fun getValidatedPurchasesBefore(month: String): List<ValidatedPurchase> {
        return savedPurchases
            .filter { it.month < month }
            .map { ValidatedPurchase(it.productId, it.quantity) }
    }

    override suspend fun saveProduct(product: FinancialProductEntity): Long = product.id

    override suspend fun removeProduct(product: FinancialProductEntity) = Unit

    override suspend fun exportCsv(): String = "section;id\n"

    override suspend fun refreshPrice(product: FinancialProductEntity): PriceQuote {
        refreshRequests.add(product.id)
        productsFlow.value = productsFlow.value.map {
            if (it.id == product.id) {
                it.copy(
                    yahooSymbol = refreshQuote.symbol,
                    lastPriceCents = refreshQuote.priceCents,
                    lastPriceCurrency = refreshQuote.currency,
                    lastPriceFetchedAtMillis = refreshQuote.fetchedAtMillis,
                )
            } else {
                it
            }
        }
        return refreshQuote
    }

    override suspend fun validateMonth(
        month: String,
        dcaAmountCents: Long,
        cashRemainingCents: Long,
        purchases: List<MonthlyPurchaseEntity>,
    ) {
        validatedPlans[month] = MonthlyPlanEntity(
            month = month,
            dcaAmountCents = dcaAmountCents,
            cashRemainingCents = cashRemainingCents,
            isValidated = true,
        )
        savedPurchases.clear()
        savedPurchases.addAll(purchases)
    }
}
