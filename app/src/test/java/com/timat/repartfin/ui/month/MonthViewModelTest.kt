package com.timat.repartfin.ui.month

import com.timat.repartfin.MainDispatcherRule
import com.timat.repartfin.data.local.FinancialProductEntity
import com.timat.repartfin.testing.FakeFinanceRepository
import com.timat.repartfin.testing.FakePreferences
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.time.YearMonth

@OptIn(ExperimentalCoroutinesApi::class)
class MonthViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(dispatcher)

    private val clockMillis = 1_800_000_000_000L
    private val month = YearMonth.of(2026, 11)

    @Test
    fun blankDcaShowsNoPlanAndCannotValidate() = runTest {
        val repository = FakeFinanceRepository(initialProducts = listOf(product(id = 1, priceCents = 1_000)))
        val viewModel = viewModel(repository)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.hasDca)
        assertTrue(state.rows.isEmpty())
        assertFalse(state.canValidate)
    }

    @Test
    fun dcaSplitsIntoPartsByTargetAndPrice() = runTest {
        val repository = FakeFinanceRepository(initialProducts = listOf(product(id = 1, priceCents = 1_000)))
        val viewModel = viewModel(repository)
        advanceUntilIdle()

        viewModel.setDcaText("100")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.hasDca)
        assertEquals(1, state.rows.size)
        assertEquals(BigDecimal("10"), state.rows.single().quantity)
        assertEquals(10_000L, state.totalReservedCents)
        assertEquals(0L, state.cashAfterReserveCents)
        assertTrue(state.canValidate)
        assertEquals("100", repository.getPlan("2026-11")?.dcaAmountCents?.let { (it / 100).toString() })
    }

    @Test
    fun confirmedValidationStoresPlanWithCashRemainingFromEnteredAmounts() = runTest {
        val repository = FakeFinanceRepository(initialProducts = listOf(product(id = 1, priceCents = 1_000)))
        val viewModel = viewModel(repository)
        advanceUntilIdle()
        viewModel.setDcaText("100")
        advanceUntilIdle()

        viewModel.openValidation()
        viewModel.updateValidationLine(productId = 1L, amountText = "99,50")
        viewModel.confirmValidation()
        advanceUntilIdle()

        val plan = repository.getPlan("2026-11")!!
        assertTrue(plan.isValidated)
        assertEquals(10_000L, plan.dcaAmountCents)
        assertEquals(50L, plan.cashRemainingCents)
        assertEquals(MonthStatus.Validated, viewModel.uiState.value.status)
        assertEquals(50L, viewModel.uiState.value.validatedCashRemainingCents)
    }

    @Test
    fun editingValidationAmountChangesCashRemaining() = runTest {
        val repository = FakeFinanceRepository(initialProducts = listOf(product(id = 1, priceCents = 1_000)))
        val viewModel = viewModel(repository)
        advanceUntilIdle()
        viewModel.setDcaText("100")
        advanceUntilIdle()
        viewModel.openValidation()

        assertEquals(0L, viewModel.uiState.value.validation!!.cashRemainingCents)

        viewModel.updateValidationLine(productId = 1L, amountText = "90")

        assertEquals(1_000L, viewModel.uiState.value.validation!!.cashRemainingCents)
    }

    @Test
    fun reopenLastValidatedMonthRemovesPurchasesAndReturnsToDraft() = runTest {
        val repository = FakeFinanceRepository(initialProducts = listOf(product(id = 1, priceCents = 1_000)))
        val viewModel = viewModel(repository)
        advanceUntilIdle()
        viewModel.setDcaText("100")
        advanceUntilIdle()
        viewModel.openValidation()
        viewModel.confirmValidation()
        advanceUntilIdle()
        assertEquals(BigDecimal("10"), repository.products.value.single().currentQuantity)

        viewModel.reopenMonth()
        advanceUntilIdle()

        assertTrue(repository.getPurchasesForMonth("2026-11").isEmpty())
        assertEquals(BigDecimal.ZERO, repository.products.value.single().currentQuantity)
        assertFalse(repository.getPlan("2026-11")!!.isValidated)
        assertEquals(MonthStatus.Draft, viewModel.uiState.value.status)
    }

    private fun viewModel(
        repository: FakeFinanceRepository,
        preferences: FakePreferences = FakePreferences(initialSafetyMarginBps = 0),
    ) = MonthViewModel(
        repository = repository,
        preferences = preferences,
        computeDispatcher = dispatcher,
        clockMillis = { clockMillis },
        currentMonth = { month },
    )

    private fun product(id: Long, priceCents: Long) = FinancialProductEntity(
        id = id,
        name = "Product $id",
        accountType = "PEA",
        isin = "FR001400U5Q4",
        targetAllocationBps = 10_000,
        currentQuantity = BigDecimal.ZERO,
        yahooSymbol = "TEST.PA",
        lastPriceCents = priceCents,
        lastPriceCurrency = "EUR",
        lastPriceFetchedAtMillis = clockMillis,
    )
}
