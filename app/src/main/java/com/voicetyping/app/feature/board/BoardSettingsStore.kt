package com.voicetyping.app.feature.board

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** 白板显示设置，落 SharedPreferences */
class BoardSettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("board_settings", Context.MODE_PRIVATE)

    var fontSizeSp by mutableFloatStateOf(prefs.getFloat(KEY_FONT, 14f))
        private set

    var showGrid by mutableStateOf(prefs.getBoolean(KEY_GRID, true))
        private set

    var showEdgeLabel by mutableStateOf(prefs.getBoolean(KEY_EDGE_LABEL, true))
        private set

    var showArrow by mutableStateOf(prefs.getBoolean(KEY_ARROW, true))
        private set

    fun updateFontSize(value: Float) {
        val clamped = value.coerceIn(MIN_FONT, MAX_FONT)
        fontSizeSp = clamped
        prefs.edit().putFloat(KEY_FONT, clamped).apply()
    }

    fun updateShowGrid(value: Boolean) {
        showGrid = value
        prefs.edit().putBoolean(KEY_GRID, value).apply()
    }

    fun updateShowEdgeLabel(value: Boolean) {
        showEdgeLabel = value
        prefs.edit().putBoolean(KEY_EDGE_LABEL, value).apply()
    }

    fun updateShowArrow(value: Boolean) {
        showArrow = value
        prefs.edit().putBoolean(KEY_ARROW, value).apply()
    }

    companion object {
        const val MIN_FONT = 10f
        const val MAX_FONT = 24f
        private const val KEY_FONT = "font_size_sp"
        private const val KEY_GRID = "show_grid"
        private const val KEY_EDGE_LABEL = "show_edge_label"
        private const val KEY_ARROW = "show_arrow"
    }
}