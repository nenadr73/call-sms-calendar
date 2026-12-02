package com.example.callsmstocalendar

import android.content.Context
import android.content.SharedPreferences

class PrefsManager(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("call_sms_calendar_prefs", Context.MODE_PRIVATE)

    var targetCalendarId: Long
        get() = prefs.getLong(KEY_TARGET_CALENDAR_ID, -1L)
        set(value) = prefs.edit().putLong(KEY_TARGET_CALENDAR_ID, value).apply()

    var autoSyncEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_SYNC, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_SYNC, value).apply()

    var trackCalls: Boolean
        get() = prefs.getBoolean(KEY_TRACK_CALLS, true)
        set(value) = prefs.edit().putBoolean(KEY_TRACK_CALLS, value).apply()

    var trackMissedCalls: Boolean
        get() = prefs.getBoolean(KEY_TRACK_MISSED, true)
        set(value) = prefs.edit().putBoolean(KEY_TRACK_MISSED, value).apply()

    var trackSms: Boolean
        get() = prefs.getBoolean(KEY_TRACK_SMS, true)
        set(value) = prefs.edit().putBoolean(KEY_TRACK_SMS, value).apply()

    var includeSmsBody: Boolean
        get() = prefs.getBoolean(KEY_INCLUDE_SMS_BODY, true)
        set(value) = prefs.edit().putBoolean(KEY_INCLUDE_SMS_BODY, value).apply()

    var lookbackDays: Int
        get() = prefs.getInt(KEY_LOOKBACK_DAYS, 7).coerceIn(1, 365)
        set(value) = prefs.edit().putInt(KEY_LOOKBACK_DAYS, value.coerceIn(1, 365)).apply()

    var lastSyncRunTime: Long
        get() = prefs.getLong(KEY_LAST_SYNC_RUN, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_SYNC_RUN, value).apply()

    var lastSyncLog: String
        get() = prefs.getString(KEY_LAST_SYNC_LOG, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LAST_SYNC_LOG, value).apply()

    fun appendSyncLog(entry: String, maxLines: Int = 500) {
        val cleanEntry = entry.trim()
        if (cleanEntry.isEmpty()) return
        val existing = lastSyncLog.trim()
        val combined = if (existing.isEmpty()) {
            cleanEntry
        } else {
            "$cleanEntry\n────────────────────\n$existing"
        }
        val lines = combined.lineSequence().take(maxLines).joinToString("\n")
        lastSyncLog = lines
    }

    fun clearSyncLog() {
        lastSyncLog = ""
    }

    companion object {
        private const val KEY_TARGET_CALENDAR_ID = "target_calendar_id"
        private const val KEY_AUTO_SYNC = "auto_sync"
        private const val KEY_TRACK_CALLS = "track_calls"
        private const val KEY_TRACK_MISSED = "track_missed"
        private const val KEY_TRACK_SMS = "track_sms"
        private const val KEY_INCLUDE_SMS_BODY = "include_sms_body"
        private const val KEY_LOOKBACK_DAYS = "lookback_days"
        private const val KEY_LAST_SYNC_RUN = "last_sync_run"
        private const val KEY_LAST_SYNC_LOG = "last_sync_log"
    }
}
