package com.timat.repartfin.ui.settings

import com.timat.repartfin.MainDispatcherRule
import com.timat.repartfin.testing.FakeFinanceRepository
import com.timat.repartfin.testing.FakePreferences
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun initialMarginTextShowsStoredPercent() {
        val viewModel = SettingsViewModel(FakeFinanceRepository(), FakePreferences(initialSafetyMarginBps = 200))

        assertEquals("2", viewModel.uiState.value.safetyMarginText)
        assertNull(viewModel.uiState.value.safetyMarginError)
    }

    @Test
    fun validMarginIsStoredAsBasisPoints() {
        val preferences = FakePreferences(initialSafetyMarginBps = 200)
        val viewModel = SettingsViewModel(FakeFinanceRepository(), preferences)

        viewModel.setSafetyMargin("3")

        assertEquals(listOf(300), preferences.writes)
        assertEquals(300, preferences.safetyMarginBps.value)
        assertNull(viewModel.uiState.value.safetyMarginError)
        assertEquals("3", viewModel.uiState.value.safetyMarginText)
    }

    @Test
    fun marginAboveTwentyPercentShowsErrorAndIsNotStored() {
        val preferences = FakePreferences(initialSafetyMarginBps = 200)
        val viewModel = SettingsViewModel(FakeFinanceRepository(), preferences)

        viewModel.setSafetyMargin("25")

        assertNotNull(viewModel.uiState.value.safetyMarginError)
        assertEquals(emptyList<Int>(), preferences.writes)
        assertEquals(200, preferences.safetyMarginBps.value)
    }

    @Test
    fun unparsableMarginShowsErrorAndIsNotStored() {
        val preferences = FakePreferences(initialSafetyMarginBps = 200)
        val viewModel = SettingsViewModel(FakeFinanceRepository(), preferences)

        viewModel.setSafetyMargin("abc")

        assertNotNull(viewModel.uiState.value.safetyMarginError)
        assertEquals(emptyList<Int>(), preferences.writes)
    }

    @Test
    fun exportCsvExposesRepositoryContentUntilShared() = runTest {
        val repository = FakeFinanceRepository().apply { csvContent = "section;id\nproduct;1\n" }
        val viewModel = SettingsViewModel(repository, FakePreferences())

        viewModel.exportCsv()
        advanceUntilIdle()

        assertEquals("section;id\nproduct;1\n", viewModel.uiState.value.csvExportContent)

        viewModel.exportShared()

        assertNull(viewModel.uiState.value.csvExportContent)
    }

    @Test
    fun exportFailedClearsContentAndShowsMessage() = runTest {
        val repository = FakeFinanceRepository().apply { csvContent = "x" }
        val viewModel = SettingsViewModel(repository, FakePreferences())
        viewModel.exportCsv()
        advanceUntilIdle()

        viewModel.exportFailed("Export impossible")

        assertNull(viewModel.uiState.value.csvExportContent)
        assertEquals("Export impossible", viewModel.uiState.value.message)
        viewModel.messageShown()
        assertNull(viewModel.uiState.value.message)
    }
}
