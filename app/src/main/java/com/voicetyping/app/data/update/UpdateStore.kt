package com.voicetyping.app.data.update

import android.content.Context
import android.content.SharedPreferences

/** 更新相关本地偏好：自动检查开关、上次检查时间、已忽略的版本。 */
class UpdateStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("update_prefs", Context.MODE_PRIVATE)

    var autoCheck: Boolean
        get() = prefs.getBoolean(KEY_AUTO_CHECK, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_CHECK, value).apply()
        }

    var lastCheckAt: Long
        get() = prefs.getLong(KEY_LAST_CHECK_AT, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LAST_CHECK_AT, value).apply()
        }

    var ignoredVersion: String
        get() = prefs.getString(KEY_IGNORED_VERSION, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_IGNORED_VERSION, value).apply()
        }

    /** 上次下载成功的加速线路前缀，空字符串表示直连；下次优先复用它，省掉测速时间。 */
    var preferredMirror: String
        get() = prefs.getString(KEY_PREFERRED_MIRROR, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_PREFERRED_MIRROR, value).apply()
        }

    /** 是否值得在进入书架时再查一次：开关打开且距上次检查超过间隔。 */
    fun shouldCheckSilently(now: Long, intervalMs: Long): Boolean =
        autoCheck && now - lastCheckAt >= intervalMs

    fun markChecked(now: Long) {
        prefs.edit().putLong(KEY_LAST_CHECK_AT, now).apply()
    }

    private companion object {
        const val KEY_AUTO_CHECK = "auto_check"
        const val KEY_LAST_CHECK_AT = "last_check_at"
        const val KEY_IGNORED_VERSION = "ignored_version"
        const val KEY_PREFERRED_MIRROR = "preferred_mirror"
    }
}