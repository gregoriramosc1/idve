package com.example.util

import android.content.Context

/**
 * Coordinates app-lock state across cold starts, background/foreground transitions,
 * and temporary external system pickers (camera, gallery, SAF PDF picker, share sheets).
 */
object AppLockGuard {

    private const val PREFS_NAME = "idve_lock_prefs"
    private const val KEY_APP_LOCK_PREFIX = "app_lock_enabled_"

    @Volatile
    private var suppressNextRelock: Boolean = false

    @Volatile
    private var suppressTimestampMs: Long = 0L

    private const val SUPPRESS_TTL_MS = 120_000L

    /**
     * Call immediately before launching an in-flow system picker (camera, gallery,
     * document picker, share sheet) so returning to the app does not re-lock the wallet.
     */
    fun suppressNextRelock() {
        suppressNextRelock = true
        suppressTimestampMs = System.currentTimeMillis()
    }

    /**
     * Consumes the suppression flag if it is still within a reasonable time window.
     */
    fun consumeRelockSuppression(): Boolean {
        val suppressed = suppressNextRelock
        val age = System.currentTimeMillis() - suppressTimestampMs
        suppressNextRelock = false
        suppressTimestampMs = 0L
        return suppressed && age in 0..SUPPRESS_TTL_MS
    }

    fun isAppLockEnabledCached(context: Context, userId: String): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean("$KEY_APP_LOCK_PREFIX$userId", true)
    }

    fun setAppLockEnabledCached(context: Context, userId: String, enabled: Boolean) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean("$KEY_APP_LOCK_PREFIX$userId", enabled).apply()
    }
}
