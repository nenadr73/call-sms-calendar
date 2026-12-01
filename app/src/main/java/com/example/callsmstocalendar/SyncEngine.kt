package com.example.callsmstocalendar

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CallLog
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Telephony
import androidx.core.content.ContextCompat
import java.util.TimeZone

data class CalendarInfo(
    val id: Long,
    val displayName: String,
    val accountName: String,
    val accountType: String
)

object SyncEngine {

    private const val FIVE_MINUTES_MS = 5 * 60 * 1000L
    private const val ONE_DAY_MS = 24L * 60 * 60 * 1000L
    private val LOG_ID_REGEX = Regex("\\[log_id:(call_\\d+|sms_\\d+)\\]")

    private class ExistingEventsIndex(
        val logIds: MutableSet<String> = HashSet(),
        val startAndTitle: MutableSet<Pair<Long, String>> = HashSet()
    ) {
        fun contains(logId: String, dtStart: Long, title: String): Boolean {
            return logIds.contains(logId) || startAndTitle.contains(dtStart to title)
        }

        fun add(logId: String, dtStart: Long, title: String) {
            logIds.add(logId)
            startAndTitle.add(dtStart to title)
        }
    }

    fun getWritableCalendars(context: Context): List<CalendarInfo> {
        if (!hasPermission(context, Manifest.permission.READ_CALENDAR)) return emptyList()

        val list = mutableListOf<CalendarInfo>()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL
        )

        val selection = "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?"
        val selectionArgs = arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString())

        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            null
        )?.use { cursor ->
            val idxId = cursor.getColumnIndexOrThrow(CalendarContract.Calendars._ID)
            val idxName = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
            val idxAccName = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.ACCOUNT_NAME)
            val idxAccType = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.ACCOUNT_TYPE)

            while (cursor.moveToNext()) {
                list.add(
                    CalendarInfo(
                        id = cursor.getLong(idxId),
                        displayName = cursor.getString(idxName) ?: "Kalendar",
                        accountName = cursor.getString(idxAccName) ?: "",
                        accountType = cursor.getString(idxAccType) ?: ""
                    )
                )
            }
        }

        // Prioritize Google calendars first
        return list.sortedByDescending { it.accountType == "com.google" }
    }

    @Synchronized
    fun syncNow(context: Context): Int {
        val prefs = PrefsManager(context)
        val calendarId = prefs.targetCalendarId
        if (calendarId <= 0L) return 0
        if (!hasPermission(context, Manifest.permission.WRITE_CALENDAR) ||
            !hasPermission(context, Manifest.permission.READ_CALENDAR)
        ) {
            return 0
        }

        val sinceMs = System.currentTimeMillis() - (prefs.lookbackDays.toLong() * ONE_DAY_MS)
        val existingIndex = loadExistingEventsIndex(context, calendarId, sinceMs - 60_000L)
        var insertedCount = 0

        if ((prefs.trackCalls || prefs.trackMissedCalls) &&
            hasPermission(context, Manifest.permission.READ_CALL_LOG)
        ) {
            insertedCount += syncCalls(context, prefs, calendarId, sinceMs, existingIndex)
        }

        if (prefs.trackSms && hasPermission(context, Manifest.permission.READ_SMS)) {
            insertedCount += syncSms(context, prefs, calendarId, sinceMs, existingIndex)
        }

        prefs.lastSyncRunTime = System.currentTimeMillis()
        return insertedCount
    }

    private fun loadExistingEventsIndex(
        context: Context,
        calendarId: Long,
        fromMs: Long
    ): ExistingEventsIndex {
        val index = ExistingEventsIndex()
        val projection = arrayOf(
            CalendarContract.Events.DTSTART,
            CalendarContract.Events.TITLE,
            CalendarContract.Events.DESCRIPTION
        )
        val selection = "${CalendarContract.Events.CALENDAR_ID} = ? AND ${CalendarContract.Events.DTSTART} >= ?"
        val args = arrayOf(calendarId.toString(), fromMs.toString())

        context.contentResolver.query(
            CalendarContract.Events.CONTENT_URI,
            projection,
            selection,
            args,
            null
        )?.use { cursor ->
            val idxStart = cursor.getColumnIndexOrThrow(CalendarContract.Events.DTSTART)
            val idxTitle = cursor.getColumnIndexOrThrow(CalendarContract.Events.TITLE)
            val idxDesc = cursor.getColumnIndexOrThrow(CalendarContract.Events.DESCRIPTION)

            while (cursor.moveToNext()) {
                val dtStart = cursor.getLong(idxStart)
                val title = cursor.getString(idxTitle) ?: ""
                val desc = cursor.getString(idxDesc) ?: ""

                index.startAndTitle.add(dtStart to title)
                LOG_ID_REGEX.find(desc)?.groupValues?.getOrNull(1)?.let { logId ->
                    index.logIds.add(logId)
                }
            }
        }
        return index
    }

    private fun syncCalls(
        context: Context,
        prefs: PrefsManager,
        calendarId: Long,
        sinceMs: Long,
        existingIndex: ExistingEventsIndex
    ): Int {
        var count = 0

        val projection = arrayOf(
            CallLog.Calls._ID,
            CallLog.Calls.NUMBER,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.TYPE,
            CallLog.Calls.DATE,
            CallLog.Calls.DURATION
        )

        context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            projection,
            "${CallLog.Calls.DATE} >= ?",
            arrayOf(sinceMs.toString()),
            "${CallLog.Calls.DATE} ASC"
        )?.use { cursor ->
            val idxId = cursor.getColumnIndexOrThrow(CallLog.Calls._ID)
            val idxNum = cursor.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
            val idxName = cursor.getColumnIndexOrThrow(CallLog.Calls.CACHED_NAME)
            val idxType = cursor.getColumnIndexOrThrow(CallLog.Calls.TYPE)
            val idxDate = cursor.getColumnIndexOrThrow(CallLog.Calls.DATE)
            val idxDur = cursor.getColumnIndexOrThrow(CallLog.Calls.DURATION)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idxId)
                val number = cursor.getString(idxNum) ?: "Nepoznat broj"
                val cachedName = cursor.getString(idxName)
                val type = cursor.getInt(idxType)
                val dateMs = cursor.getLong(idxDate)
                val durationSec = cursor.getLong(idxDur)

                val isMissed = type == CallLog.Calls.MISSED_TYPE || type == CallLog.Calls.REJECTED_TYPE
                if (isMissed && !prefs.trackMissedCalls) continue
                if (!isMissed && !prefs.trackCalls) continue

                val displayName = cachedName?.takeIf { it.isNotBlank() }
                    ?: lookupContactName(context, number)
                    ?: number

                val prefix = when (type) {
                    CallLog.Calls.INCOMING_TYPE -> "\uD83D\uDCDE Dolazni"
                    CallLog.Calls.OUTGOING_TYPE -> "\uD83D\uDCE4 Odlazni"
                    CallLog.Calls.MISSED_TYPE -> "\u274C Propušten"
                    CallLog.Calls.REJECTED_TYPE -> "\uD83D\uDEAB Odbijen"
                    else -> "\uD83D\uDCDE Poziv"
                }

                val title = "$prefix: $displayName"
                val logId = "call_$id"

                if (existingIndex.contains(logId, dateMs, title)) continue

                val endMs = if (!isMissed && durationSec > 0) {
                    dateMs + (durationSec * 1000L)
                } else {
                    dateMs + FIVE_MINUTES_MS
                }

                val description = buildString {
                    append("Broj: $number\n")
                    if (!isMissed) {
                        append("Trajanje: ${formatDuration(durationSec)}\n")
                    }
                    append("[log_id:$logId]")
                }

                if (insertCalendarEvent(context, calendarId, title, description, dateMs, endMs)) {
                    existingIndex.add(logId, dateMs, title)
                    count++
                }
            }
        }
        return count
    }

    private fun syncSms(
        context: Context,
        prefs: PrefsManager,
        calendarId: Long,
        sinceMs: Long,
        existingIndex: ExistingEventsIndex
    ): Int {
        var count = 0

        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.TYPE,
            Telephony.Sms.DATE,
            Telephony.Sms.BODY
        )

        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            projection,
            "${Telephony.Sms.DATE} >= ?",
            arrayOf(sinceMs.toString()),
            "${Telephony.Sms.DATE} ASC"
        )?.use { cursor ->
            val idxId = cursor.getColumnIndexOrThrow(Telephony.Sms._ID)
            val idxAddr = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val idxType = cursor.getColumnIndexOrThrow(Telephony.Sms.TYPE)
            val idxDate = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)
            val idxBody = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idxId)
                val address = cursor.getString(idxAddr) ?: "Nepoznat broj"
                val type = cursor.getInt(idxType)
                val dateMs = cursor.getLong(idxDate)
                val body = cursor.getString(idxBody) ?: ""

                if (type != Telephony.Sms.MESSAGE_TYPE_INBOX &&
                    type != Telephony.Sms.MESSAGE_TYPE_SENT
                ) {
                    continue
                }

                val displayName = lookupContactName(context, address) ?: address
                val prefix = if (type == Telephony.Sms.MESSAGE_TYPE_INBOX) {
                    "\uD83D\uDCAC SMS (Primljen)"
                } else {
                    "\uD83D\uDCAC SMS (Poslat)"
                }

                val title = "$prefix: $displayName"
                val logId = "sms_$id"

                if (existingIndex.contains(logId, dateMs, title)) continue

                val endMs = dateMs + FIVE_MINUTES_MS
                val description = buildString {
                    append("Broj: $address\n")
                    if (prefs.includeSmsBody && body.isNotBlank()) {
                        append("\nPoruka:\n$body\n")
                    }
                    append("\n[log_id:$logId]")
                }

                if (insertCalendarEvent(context, calendarId, title, description, dateMs, endMs)) {
                    existingIndex.add(logId, dateMs, title)
                    count++
                }
            }
        }
        return count
    }

    private fun insertCalendarEvent(
        context: Context,
        calendarId: Long,
        title: String,
        description: String,
        startMs: Long,
        endMs: Long
    ): Boolean {
        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calendarId)
            put(CalendarContract.Events.TITLE, title)
            put(CalendarContract.Events.DESCRIPTION, description)
            put(CalendarContract.Events.DTSTART, startMs)
            put(CalendarContract.Events.DTEND, endMs)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            put(CalendarContract.Events.AVAILABILITY, CalendarContract.Events.AVAILABILITY_FREE)
        }
        return context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values) != null
    }

    private fun lookupContactName(context: Context, phoneNumber: String): String? {
        if (!hasPermission(context, Manifest.permission.READ_CONTACTS)) return null
        if (phoneNumber.isBlank()) return null

        val uri = Uri.withAppendedPath(
            ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
            Uri.encode(phoneNumber)
        )
        context.contentResolver.query(
            uri,
            arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                return cursor.getString(0)
            }
        }
        return null
    }

    private fun formatDuration(seconds: Long): String {
        val mins = seconds / 60
        val secs = seconds % 60
        return if (mins > 0) "${mins}m ${secs}s" else "${secs}s"
    }

    private fun hasPermission(context: Context, permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }
}
