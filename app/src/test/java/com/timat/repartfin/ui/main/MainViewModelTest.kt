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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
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
    fun initialMonthDefaultsToCurrentMonthWhenNoPlanIsValidated() = runTest {
        val viewModel = MainViewModel(FakeRepository())

        assertEquals(YearMonth.now(), viewModel.uiState.value.month)
    }

    @Test
    fun initialMonthUsesLatestValidatedMonth() = runTest {
        val repository = FakeRepository()
        val olderMonth = YearMonth.now().minusMonths(2).toString()
        val latestMonth = YearMonth.now().minusMonths(1).toString()
        repository.validatedPlans[olderMonth] = MonthlyPlanEntity(
            month = olderMonth,
            dcaAmountCents = 20_000,
            cashRemainingCents = 100,
            isValidated = true,
        )
        repository.validatedPlans[latestMonth] = MonthlyPlanEntity(
            month = latestMonth,
            dcaAmountCents = 30_000,
            cashRemainingCents = 250,
            isValidated = true,
        )

        val viewModel = MainViewModel(repository, initialSafetyMarginPercent = "0")

        assertEquals(YearMonth.parse(latestMonth), viewModel.uiState.value.month)
        assertEquals("300,00", viewModel.uiState.value.dcaText)
        assertTrue(viewModel.uiState.value.isValidated)
    }

    @Test
    fun validationStoresPurchasesAndAdvancesMonth() = runTest {
        val repository = FakeRepository(
            initialProducts = listOf(
                product(id = 1, targetBps = 10_000, priceCents = 1_000),
            ),
        )
        val viewModel = MainViewModel(repository, initialSafetyMarginPercent = "0")
        viewModel.setDcaText("10")

        val validatedMonth = viewModel.uiState.value.month
        viewModel.validateMonth()

        assertEquals(validatedMonth.plusMonths(1), viewModel.uiState.value.month)
        assertNotNull(repository.validatedPlans[validatedMonth.toString()])
        assertEquals(BigDecimal.ONE, repository.savedPurchases.single().quantity)
        assertEquals(1_000L, repository.savedPurchases.single().priceCents)
    }

    @Test
    fun peaValidationUsesRoundedWholeEuroPriceAndCash() = runTest {
        val repository = FakeRepository(
            initialProducts = listOf(
                product(id = 1, targetBps = 10_000, priceCents = 1_551),
            ),
            refreshQuote = PriceQuote(
                priceCents = 1_551,
                currency = "EUR",
                symbol = "ABC.PA",
                fetchedAtMillis = 1L,
                state = PriceState.Fresh,
            ),
        )
        val viewModel = MainViewModel(repository, initialSafetyMarginPercent = "0")
        viewModel.setDcaText("32")

        assertEquals(1_600L, viewModel.uiState.value.rows.single().calculationPriceCents)
        assertEquals(3_200L, viewModel.uiState.value.totalInvestedCents)
        assertEquals(0L, viewModel.uiState.value.cashRemainingCents)

        val validatedMonth = viewModel.uiState.value.month
        viewModel.validateMonth()

        assertEquals(1_600L, repository.savedPurchases.single().priceCents)
        assertEquals(3_200L, repository.savedPurchases.single().investedAmountCents)
        assertEquals(0L, repository.validatedPlans.getValue(validatedMonth.toString()).cashRemainingCents)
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
        val viewModel = MainViewModel(repository, initialSafetyMarginPercent = "0")
        viewModel.setDcaText("10")

        viewModel.refreshPrices()

        assertEquals(null, viewModel.uiState.value.error)
        assertEquals(BigDecimal.ONE, viewModel.uiState.value.rows.single().proposedQuantity)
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
    fun safetyMarginUsesAHigherPriceToKeepCashForAMarketRise() = runTest {
        val viewModel = MainViewModel(
            FakeRepository(
                initialProducts = listOf(
                    product(id = 1, targetBps = 10_000, priceCents = 1_000),
                ),
            ),
        )
        viewModel.setDcaText("21")

        val row = viewModel.uiState.value.rows.single()
        assertEquals(1_100L, row.calculationPriceCents)
        assertEquals(BigDecimal.ONE, row.proposedQuantity)
        assertEquals(1_000L, viewModel.uiState.value.cashRemainingCents)
    }

    @Test
    fun cachedRefreshDoesNotClaimThatThePriceWasUpdated() = runTest {
        val viewModel = MainViewModel(
            FakeRepository(
                initialProducts = listOf(
                    product(id = 1, targetBps = 10_000, priceCents = 1_000),
                ),
                refreshQuote = PriceQuote(
                    priceCents = 1_000,
                    currency = "EUR",
                    symbol = "ABC.PA",
                    fetchedAtMillis = 1L,
                    state = PriceState.Cached,
                ),
            ),
        )

        viewModel.refreshPrices()

        assertEquals(
            "Aucun prix récent obtenu ; prix enregistrés conservés.",
            viewModel.uiState.value.snackbarMessage,
        )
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

        val viewModel = MainViewModel(repository, initialSafetyMarginPercent = "0")
        viewModel.nextMonth()
        viewModel.setDcaText("10")

        assertEquals(500L, viewModel.uiState.value.previousCashCents)
        assertEquals(1_500L, viewModel.uiState.value.availableBudgetCents)
        assertEquals(BigDecimal.ONE, viewModel.uiState.value.rows.single().proposedQuantity)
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
        viewModel.nextMonth()

        assertEquals("300,00", viewModel.uiState.value.dcaText)
        assertEquals(250L, viewModel.uiState.value.previousCashCents)
    }

    @Test
    fun realCsvImportSyncsCurrentQuantitiesFromWholeCsv() = runTest {
        val month = YearMonth.now()
        val repository = FakeRepository(
            initialProducts = listOf(
                product(
                    id = 1,
                    targetBps = 10_000,
                    priceCents = 1_000,
                    isin = "IE0002XZSHO1",
                    accountType = "PEA",
                ),
            ),
        )
        val viewModel = MainViewModel(repository)
        viewModel.setDcaText("300")

        viewModel.previewRealCsvImport(
            """
            "date","account_type","category","type","symbol","shares","amount","currency"
            "${month.minusMonths(1)}-02","PEA","TRADING","BUY","IE0002XZSHO1","28.0000000000","-168.17","EUR"
            "${month}-02","PEA","TRADING","SELL","IE0002XZSHO1","-3.0000000000","19.50","EUR"
            "${month}-02","PEA","CASH","TRANSFER_IN","","","","EUR"
            """.trimIndent(),
        )

        assertEquals(BigDecimal("25.0000000000"), viewModel.uiState.value.realCsvImportPreview?.holdings?.single()?.quantity)
        viewModel.applyRealCsvImport()

        assertEquals(month, viewModel.uiState.value.month)
        assertTrue(repository.validatedPlans.isEmpty())
        assertTrue(repository.savedPurchases.isEmpty())
        assertEquals(BigDecimal("25.0000000000"), repository.currentProducts().single().currentQuantity)
    }

    @Test
    fun realCsvImportResetsTrackedProductsMissingFromCsvToZero() = runTest {
        val month = YearMonth.now()
        val repository = FakeRepository(
            initialProducts = listOf(
                product(
                    id = 1,
                    targetBps = 5_000,
                    priceCents = 1_000,
                    isin = "IE0002XZSHO1",
                    accountType = "PEA",
                ).copy(currentQuantity = BigDecimal("10")),
                product(
                    id = 2,
                    targetBps = 5_000,
                    priceCents = 1_000,
                    isin = "US02079K3059",
                    accountType = "CTO",
                ).copy(currentQuantity = BigDecimal("4")),
            ),
        )
        val viewModel = MainViewModel(repository)
        viewModel.setDcaText("300")

        viewModel.previewRealCsvImport(
            """
            "date","account_type","category","type","symbol","shares","amount","currency"
            "${month}-02","PEA","TRADING","BUY","IE0002XZSHO1","28.0000000000","-168.17","EUR"
            """.trimIndent(),
        )

        assertEquals(BigDecimal.ZERO, viewModel.uiState.value.realCsvImportPreview?.holdings?.first { it.productId == 2L }?.quantity)
        viewModel.applyRealCsvImport()

        val products = repository.currentProducts().associateBy { it.id }
        assertEquals(BigDecimal("28.0000000000"), products.getValue(1L).currentQuantity)
        assertEquals(BigDecimal.ZERO, products.getValue(2L).currentQuantity)
    }

    @Test
    fun validationUpdatesCurrentProductQuantity() = runTest {
        val month = YearMonth.now()
        val repository = FakeRepository(
            initialProducts = listOf(
                product(
                    id = 1,
                    targetBps = 10_000,
                    priceCents = 1_000,
                    isin = "IE0002XZSHO1",
                    accountType = "PEA",
                ).copy(currentQuantity = BigDecimal("2")),
            ),
        )
        val viewModel = MainViewModel(repository, initialSafetyMarginPercent = "0")
        viewModel.setDcaText("30")

        viewModel.validateMonth()

        assertEquals(BigDecimal("5"), repository.currentProducts().single().currentQuantity.stripTrailingZeros())
    }

    private fun product(
        id: Long,
        targetBps: Int,
        priceCents: Long?,
        currency: String? = "EUR",
        isin: String = "FR000000000$id",
        accountType: String = "PEA",
    ): FinancialProductEntity {
        return FinancialProductEntity(
            id = id,
            name = "Product $id",
            accountType = accountType,
            isin = isin,
            targetAllocationBps = targetBps,
            currentQuantity = BigDecimal.ZERO,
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
    fun currentProducts(): List<FinancialProductEntity> = productsFlow.value

    override fun observeAllProducts(): Flow<List<FinancialProductEntity>> = productsFlow

    override fun observeActiveProducts(): Flow<List<FinancialProductEntity>> = productsFlow

    override suspend fun getPlan(month: String): MonthlyPlanEntity? = validatedPlans[month]

    override suspend fun getLastValidatedMonth(): String? {
        return validatedPlans.values
            .filter { it.isValidated }
            .maxByOrNull { it.month }
            ?.month
    }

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

    override suspend fun syncCurrentQuantities(quantitiesByProductId: Map<Long, BigDecimal>) {
        productsFlow.value = productsFlow.value.map { product ->
            quantitiesByProductId[product.id]?.let { product.copy(currentQuantity = it) } ?: product
        }
    }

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
        val quantitiesByProductId = purchases
            .groupBy { it.productId }
            .mapValues { (_, productPurchases) ->
                productPurchases.fold(BigDecimal.ZERO) { total, purchase -> total + purchase.quantity }
            }
        productsFlow.value = productsFlow.value.map { product ->
            val addedQuantity = quantitiesByProductId[product.id] ?: BigDecimal.ZERO
            product.copy(currentQuantity = product.currentQuantity + addedQuantity)
        }
    }
}
