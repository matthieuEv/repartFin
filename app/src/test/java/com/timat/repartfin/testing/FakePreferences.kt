package com.timat.repartfin.testing

import com.timat.repartfin.PreferencesContract
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class FakePreferences(initialSafetyMarginBps: Int = 0) : PreferencesContract {
    private val safetyMargin = MutableStateFlow(initialSafetyMarginBps)
    val writes = mutableListOf<Int>()

    override val safetyMarginBps: StateFlow<Int> = safetyMargin

    override fun setSafetyMarginBps(value: Int) {
        writes += value
        safetyMargin.value = value
    }
}
