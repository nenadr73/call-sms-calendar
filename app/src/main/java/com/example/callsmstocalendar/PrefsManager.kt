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

    var lastCallTimestamp: Long
        get() {
            val saved = prefs.getLong(KEY_LAST_CALL_TS, -1L)
            if (saved == -1L) {
                val initial = System.currentTimeMillis() - ONE_HOUR_MS
                prefs.edit().putLong(KEY_LAST_CALL_TS, initial).apply()
                return initial
            }
            return saved
        }
        set(value) = prefs.edit().putLong(KEY_LAST_CALL_TS, value).apply()

    var lastSmsTimestamp: Long
        get() {
            val saved = prefs.getLong(KEY_LAST_SMS_TS, -1L)
            if (saved == -1L) {
                val initial = System.currentTimeMillis() - ONE_HOUR_MS
                prefs.edit().putLong(KEY_LAST_SMS_TS, initial).apply()
                return initial
            }
            return saved
        }
        set(value) = prefs.edit().putLong(KEY_LAST_SMS_TS, value).apply()

    var lastSyncRunTime: Long
        get() = prefs.getLong(KEY_LAST_SYNC_RUN, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_SYNC_RUN, value).apply()

    companion object {
        private const val ONE_HOUR_MS = 60 * 60 * 1000L
        private const val KEY_TARGET_CALENDAR_ID = "target_calendar_id"
        private const val KEY_AUTO_SYNC = "auto_sync"
        private const val KEY_TRACK_CALLS = "track_calls"
        private const val KEY_TRACK_MISSED = "track_missed"
        private const val KEY_TRACK_SMS = "track_sms"
        private const val KEY_INCLUDE_SMS_BODY = "include_sms_body"
        private const val KEY_LAST_CALL_TS = "last_call_ts"
        private const val KEY_LAST_SMS_TS = "last_sms_ts"
        private const val KEY_LAST_SYNC_RUN = "last_sync_run"
    }
}
