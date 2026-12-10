package com.voicetyping.app.data

import android.content.Context

/** 排版偏好，落在 SharedPreferences，读写都是同步的轻量操作。 */
class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("writer_settings", Context.MODE_PRIVATE)

    var fontSizeSp: Float
        get() = prefs.getFloat(KEY_FONT_SIZE, DEFAULT_FONT_SIZE)
        set(value) {
            prefs.edit().putFloat(KEY_FONT_SIZE, value.coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE)).apply()
        }

    var lineHeightScale: Float
        get() = prefs.getFloat(KEY_LINE_HEIGHT, DEFAULT_LINE_HEIGHT)
        set(value) {
            prefs.edit().putFloat(KEY_LINE_HEIGHT, value.coerceIn(MIN_LINE_HEIGHT, MAX_LINE_HEIGHT)).apply()
        }

    companion object {
        private const val KEY_FONT_SIZE = "font_size_sp"
        private const val KEY_LINE_HEIGHT = "line_height_scale"

        const val MIN_FONT_SIZE = 14f
        const val MAX_FONT_SIZE = 26f
        const val DEFAULT_FONT_SIZE = 18f

        const val MIN_LINE_HEIGHT = 1.2f
        const val MAX_LINE_HEIGHT = 2.2f
        const val DEFAULT_LINE_HEIGHT = 1.6f
    }
}