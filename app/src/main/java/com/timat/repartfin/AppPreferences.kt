package com.timat.repartfin

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface PreferencesContract {
    val safetyMarginBps: StateFlow<Int>
    fun setSafetyMarginBps(value: Int)
}

/** Small user preferences that do not belong to the Room history. */
class AppPreferences(context: Context) : PreferencesContract {
    private val prefs = context.getSharedPreferences("repartfin_prefs", Context.MODE_PRIVATE)

    private val _safetyMarginBps = MutableStateFlow(
        prefs.getInt(KEY_SAFETY_MARGIN_BPS, DEFAULT_SAFETY_MARGIN_BPS),
    )
    override val safetyMarginBps: StateFlow<Int> = _safetyMarginBps.asStateFlow()

    override fun setSafetyMarginBps(value: Int) {
        val clamped = value.coerceIn(0, MAX_SAFETY_MARGIN_BPS)
        prefs.edit().putInt(KEY_SAFETY_MARGIN_BPS, clamped).apply()
        _safetyMarginBps.value = clamped
    }

    companion object {
        const val DEFAULT_SAFETY_MARGIN_BPS = 200
        const val MAX_SAFETY_MARGIN_BPS = 2_000
        private const val KEY_SAFETY_MARGIN_BPS = "safety_margin_bps"
    }
}
