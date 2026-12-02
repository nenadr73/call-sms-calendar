package com.example.callsmstocalendar

import android.Manifest
import android.accounts.Account
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.CallLog
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Telephony
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class CalendarInfo(
    val id: Long,
    val displayName: String,
    val accountName: String,
    val accountType: String,
    val visible: Int = 1,
    val syncEvents: Int = 1
)

object SyncEngine {

    private const val FIVE_MINUTES_MS = 5 * 60 * 1000L
    private const val ONE_DAY_MS = 24L * 60 * 60 * 1000L
    private const val DEDUP_BUCKET_MS = 10_000L
    private const val MAX_EVENTS_PER_SYNC = 30
    private val LOG_ID_REGEX = Regex("\\[log_id:(call_\\d+|sms_\\d+)\\]")

    private class ExistingEventsIndex(
        val logIds: MutableSet<String> = HashSet(),
        val startAndTitle: MutableSet<Pair<Long, String>> = HashSet(),
        val bucketAndTitle: MutableSet<Pair<Long, String>> = HashSet(),
        var totalRows: Int = 0
    ) {
        fun contains(logId: String, dtStart: Long, title: String): Boolean {
            if (logIds.contains(logId) || startAndTitle.contains(dtStart to title)) return true
            val bucket = dtStart / DEDUP_BUCKET_MS
            return bucketAndTitle.contains(bucket to title) ||
                bucketAndTitle.contains((bucket - 1) to title) ||
                bucketAndTitle.contains((bucket + 1) to title)
        }

        fun add(logId: String, dtStart: Long, title: String) {
            logIds.add(logId)
            startAndTitle.add(dtStart to title)
            bucketAndTitle.add((dtStart / DEDUP_BUCKET_MS) to title)
        }
    }

    private data class CategoryStats(
        var total: Int = 0,
        var filteredOut: Int = 0,
        var alreadyExists: Int = 0,
        var inserted: Int = 0,
        var deferredByLimit: Int = 0,
        var failed: Int = 0,
        var newestDateMs: Long = 0L,
        val sampleInserted: MutableList<String> = mutableListOf(),
        var error: String? = null
    )

    fun getWritableCalendars(context: Context): List<CalendarInfo> {
        if (!hasPermission(context, Manifest.permission.READ_CALENDAR)) return emptyList()

        val list = mutableListOf<CalendarInfo>()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.VISIBLE,
            CalendarContract.Calendars.SYNC_EVENTS
        )

        val selection = "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?"
        val selectionArgs = arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString())

        try {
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
                val idxVisible = cursor.getColumnIndex(CalendarContract.Calendars.VISIBLE)
                val idxSync = cursor.getColumnIndex(CalendarContract.Calendars.SYNC_EVENTS)

                while (cursor.moveToNext()) {
                    list.add(
                        CalendarInfo(
                            id = cursor.getLong(idxId),
                            displayName = cursor.getString(idxName) ?: "Kalendar",
                            accountName = cursor.getString(idxAccName) ?: "",
                            accountType = cursor.getString(idxAccType) ?: "",
                            visible = if (idxVisible >= 0) cursor.getInt(idxVisible) else -1,
                            syncEvents = if (idxSync >= 0) cursor.getInt(idxSync) else -1
                        )
                    )
                }
            }
        } catch (_: Exception) {
            return emptyList()
        }

        // Prioritize Google calendars with sync enabled first
        return list.sortedWith(
            compareByDescending<CalendarInfo> { it.accountType == "com.google" }
                .thenByDescending { it.syncEvents == 1 }
        )
    }

    private fun ensureCalendarSyncEnabled(context: Context, calInfo: CalendarInfo, diag: StringBuilder) {
        if (calInfo.syncEvents == 1 && calInfo.visible == 1) return
        try {
            val uri = ContentUris.withAppendedId(CalendarContract.Calendars.CONTENT_URI, calInfo.id)
            val values = ContentValues().apply {
                put(CalendarContract.Calendars.SYNC_EVENTS, 1)
                put(CalendarContract.Calendars.VISIBLE, 1)
            }
            val updated = context.contentResolver.update(uri, values, null, null)
            diag.append("Auto-uključivanje sync=1: updated=$updated\n")
        } catch (e: Exception) {
            diag.append("Auto-uključivanje sync=1 greška: ${e.javaClass.simpleName}: ${e.message}\n")
        }
    }

    private fun requestCalendarAccountSync(calInfo: CalendarInfo, diag: StringBuilder) {
        if (calInfo.accountName.isBlank() || calInfo.accountType.isBlank()) return
        if (calInfo.accountType == CalendarContract.ACCOUNT_TYPE_LOCAL) return
        try {
            val account = Account(calInfo.accountName, calInfo.accountType)
            val extras = Bundle().apply {
                putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
                putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
            }
            ContentResolver.requestSync(account, CalendarContract.AUTHORITY, extras)
            diag.append("Poslat zahtev za Google Calendar sync.\n")
        } catch (e: Exception) {
            diag.append("requestSync greška: ${e.javaClass.simpleName}\n")
        }
    }

    fun requestAllGoogleCalendarSync(context: Context) {
        val googleAccounts = getWritableCalendars(context)
            .filter { it.accountType == "com.google" && it.accountName.isNotBlank() }
            .map { it.accountName }
            .distinct()
        for (name in googleAccounts) {
            try {
                val account = Account(name, "com.google")
                val extras = Bundle().apply {
                    putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
                    putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
                }
                ContentResolver.requestSync(account, CalendarContract.AUTHORITY, extras)
            } catch (_: Exception) {
            }
        }
    }

    @Synchronized
    fun syncNow(context: Context, source: String = "Auto"): Int {
        val prefs = PrefsManager(context)
        val calendarId = prefs.targetCalendarId
        val nowMs = System.currentTimeMillis()
        val fmt = SimpleDateFormat("dd.MM HH:mm:ss", Locale.getDefault())
        val diag = StringBuilder()
        diag.append("[$source] ${fmt.format(Date(nowMs))}\n")

        if (calendarId <= 0L) {
            diag.append("Greška: Nije izabran ciljni kalendar (ID=$calendarId).")
            prefs.appendSyncLog(diag.toString())
            return 0
        }
        if (!hasPermission(context, Manifest.permission.WRITE_CALENDAR) ||
            !hasPermission(context, Manifest.permission.READ_CALENDAR)
        ) {
            diag.append("Greška: Nedostaje dozvola za kalendar.")
            prefs.appendSyncLog(diag.toString())
            return 0
        }

        var calInfo = getWritableCalendars(context).firstOrNull { it.id == calendarId }
        if (calInfo != null) {
            if (calInfo.syncEvents == 0 || calInfo.visible == 0) {
                ensureCalendarSyncEnabled(context, calInfo, diag)
                calInfo = getWritableCalendars(context).firstOrNull { it.id == calendarId } ?: calInfo
            }
            diag.append("Kalendar: #${calInfo.id} ${calInfo.displayName} (${calInfo.accountName}) vis=${calInfo.visible} sync=${calInfo.syncEvents}\n")
        } else {
            diag.append("UPOZORENJE: Kalendar #$calendarId nije nađen među upisivim kalendarima!\n")
        }

        val sinceMs = nowMs - (prefs.lookbackDays.toLong() * ONE_DAY_MS)
        diag.append("Period: ${prefs.lookbackDays}d (od ${fmt.format(Date(sinceMs))})\n")

        val existingIndex = loadExistingEventsIndex(context, calendarId, sinceMs - 60_000L, diag)
        diag.append("Postojećih u kalendaru: ${existingIndex.totalRows} (log_id: ${existingIndex.logIds.size})\n")

        var insertedCount = 0
        var totalDeferred = 0

        if ((prefs.trackCalls || prefs.trackMissedCalls) &&
            hasPermission(context, Manifest.permission.READ_CALL_LOG)
        ) {
            val callsBudget = if (prefs.trackSms) 20 else MAX_EVENTS_PER_SYNC
            val callStats = syncCalls(context, prefs, calendarId, sinceMs, existingIndex, fmt, callsBudget)
            insertedCount += callStats.inserted
            totalDeferred += callStats.deferredByLimit
            diag.append(
                "Pozivi: nađeno=${callStats.total}, postoji=${callStats.alreadyExists}, " +
                    "filter=${callStats.filteredOut}, upisano=${callStats.inserted}, " +
                    "čeka=${callStats.deferredByLimit}, greške=${callStats.failed}\n"
            )
            if (callStats.newestDateMs > 0L) {
                diag.append("  Najnoviji poziv u telefonu: ${fmt.format(Date(callStats.newestDateMs))}\n")
            }
            callStats.error?.let { diag.append("  Greška pozivi: $it\n") }
            callStats.sampleInserted.forEach { diag.append("  + $it\n") }
        }

        if (prefs.trackSms && hasPermission(context, Manifest.permission.READ_SMS)) {
            val smsBudget = (MAX_EVENTS_PER_SYNC - insertedCount).coerceAtLeast(0)
            val smsStats = syncSms(context, prefs, calendarId, sinceMs, existingIndex, fmt, smsBudget)
            insertedCount += smsStats.inserted
            totalDeferred += smsStats.deferredByLimit
            diag.append(
                "SMS: nađeno=${smsStats.total}, postoji=${smsStats.alreadyExists}, " +
                    "filter=${smsStats.filteredOut}, upisano=${smsStats.inserted}, " +
                    "čeka=${smsStats.deferredByLimit}, greške=${smsStats.failed}\n"
            )
            if (smsStats.newestDateMs > 0L) {
                diag.append("  Najnoviji SMS u telefonu: ${fmt.format(Date(smsStats.newestDateMs))}\n")
            }
            smsStats.error?.let { diag.append("  Greška SMS: $it\n") }
            smsStats.sampleInserted.forEach { diag.append("  + $it\n") }
        }

        if (totalDeferred > 0) {
            diag.append("Zaštita limita: max $MAX_EVENTS_PER_SYNC/sync (preostalo $totalDeferred starijih, dopuniće se postepeno).\n")
        }

        if (calInfo != null && (insertedCount > 0 || source == "Ručno")) {
            requestCalendarAccountSync(calInfo, diag)
        }

        prefs.lastSyncRunTime = System.currentTimeMillis()
        prefs.appendSyncLog(diag.toString())
        return insertedCount
    }

    private fun loadExistingEventsIndex(
        context: Context,
        calendarId: Long,
        fromMs: Long,
        diag: StringBuilder
    ): ExistingEventsIndex {
        val index = ExistingEventsIndex()
        val projection = arrayOf(
            CalendarContract.Events.DTSTART,
            CalendarContract.Events.TITLE,
            CalendarContract.Events.DESCRIPTION
        )
        val selection =
            "${CalendarContract.Events.CALENDAR_ID} = ? AND ${CalendarContract.Events.DTSTART} >= ? " +
                "AND (${CalendarContract.Events.DELETED} IS NULL OR ${CalendarContract.Events.DELETED} = 0)"
        val args = arrayOf(calendarId.toString(), fromMs.toString())

        try {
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
                    index.totalRows++
                    val dtStart = cursor.getLong(idxStart)
                    val title = cursor.getString(idxTitle) ?: ""
                    val desc = cursor.getString(idxDesc) ?: ""

                    index.startAndTitle.add(dtStart to title)
                    index.bucketAndTitle.add((dtStart / DEDUP_BUCKET_MS) to title)
                    LOG_ID_REGEX.find(desc)?.groupValues?.getOrNull(1)?.let { logId ->
                        index.logIds.add(logId)
                    }
                }
            }
        } catch (e: Exception) {
            diag.append("Greška čitanja kalendara: ${e.javaClass.simpleName}: ${e.message}\n")
        }
        return index
    }

    private fun syncCalls(
        context: Context,
        prefs: PrefsManager,
        calendarId: Long,
        sinceMs: Long,
        existingIndex: ExistingEventsIndex,
        fmt: SimpleDateFormat,
        maxInsert: Int
    ): CategoryStats {
        val stats = CategoryStats()

        val projection = arrayOf(
            CallLog.Calls._ID,
            CallLog.Calls.NUMBER,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.TYPE,
            CallLog.Calls.DATE,
            CallLog.Calls.DURATION
        )

        try {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                "${CallLog.Calls.DATE} >= ?",
                arrayOf(sinceMs.toString()),
                "${CallLog.Calls.DATE} DESC"
            )?.use { cursor ->
                val idxId = cursor.getColumnIndexOrThrow(CallLog.Calls._ID)
                val idxNum = cursor.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
                val idxName = cursor.getColumnIndexOrThrow(CallLog.Calls.CACHED_NAME)
                val idxType = cursor.getColumnIndexOrThrow(CallLog.Calls.TYPE)
                val idxDate = cursor.getColumnIndexOrThrow(CallLog.Calls.DATE)
                val idxDur = cursor.getColumnIndexOrThrow(CallLog.Calls.DURATION)

                while (cursor.moveToNext()) {
                    stats.total++
                    val id = cursor.getLong(idxId)
                    val number = cursor.getString(idxNum) ?: "Nepoznat broj"
                    val cachedName = cursor.getString(idxName)
                    val type = cursor.getInt(idxType)
                    val dateMs = cursor.getLong(idxDate)
                    val durationSec = cursor.getLong(idxDur)
                    if (dateMs > stats.newestDateMs) stats.newestDateMs = dateMs

                    val isMissed = type == CallLog.Calls.MISSED_TYPE || type == CallLog.Calls.REJECTED_TYPE
                    if (isMissed && !prefs.trackMissedCalls) {
                        stats.filteredOut++
                        continue
                    }
                    if (!isMissed && !prefs.trackCalls) {
                        stats.filteredOut++
                        continue
                    }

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

                    if (existingIndex.contains(logId, dateMs, title)) {
                        stats.alreadyExists++
                        continue
                    }

                    if (stats.inserted >= maxInsert) {
                        stats.deferredByLimit++
                        continue
                    }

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

                    val insertedUri = insertCalendarEvent(context, calendarId, title, description, dateMs, endMs)
                    if (insertedUri != null) {
                        existingIndex.add(logId, dateMs, title)
                        stats.inserted++
                        if (stats.sampleInserted.size < 5) {
                            val verify = verifyEventExists(context, insertedUri)
                            stats.sampleInserted.add("${fmt.format(Date(dateMs))} $title [$logId] -> $verify")
                        }
                    } else {
                        stats.failed++
                    }
                }
            }
        } catch (e: Exception) {
            stats.error = "${e.javaClass.simpleName}: ${e.message}"
        }
        return stats
    }

    private fun syncSms(
        context: Context,
        prefs: PrefsManager,
        calendarId: Long,
        sinceMs: Long,
        existingIndex: ExistingEventsIndex,
        fmt: SimpleDateFormat,
        maxInsert: Int
    ): CategoryStats {
        val stats = CategoryStats()

        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.TYPE,
            Telephony.Sms.DATE,
            Telephony.Sms.BODY
        )

        try {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                "${Telephony.Sms.DATE} >= ?",
                arrayOf(sinceMs.toString()),
                "${Telephony.Sms.DATE} DESC"
            )?.use { cursor ->
                val idxId = cursor.getColumnIndexOrThrow(Telephony.Sms._ID)
                val idxAddr = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val idxType = cursor.getColumnIndexOrThrow(Telephony.Sms.TYPE)
                val idxDate = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)
                val idxBody = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)

                while (cursor.moveToNext()) {
                    stats.total++
                    val id = cursor.getLong(idxId)
                    val address = cursor.getString(idxAddr) ?: "Nepoznat broj"
                    val type = cursor.getInt(idxType)
                    val dateMs = cursor.getLong(idxDate)
                    val body = cursor.getString(idxBody) ?: ""
                    if (dateMs > stats.newestDateMs) stats.newestDateMs = dateMs

                    if (type != Telephony.Sms.MESSAGE_TYPE_INBOX &&
                        type != Telephony.Sms.MESSAGE_TYPE_SENT
                    ) {
                        stats.filteredOut++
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

                    if (existingIndex.contains(logId, dateMs, title)) {
                        stats.alreadyExists++
                        continue
                    }

                    if (stats.inserted >= maxInsert) {
                        stats.deferredByLimit++
                        continue
                    }

                    val endMs = dateMs + FIVE_MINUTES_MS
                    val description = buildString {
                        append("Broj: $address\n")
                        if (prefs.includeSmsBody && body.isNotBlank()) {
                            append("\nPoruka:\n$body\n")
                        }
                        append("\n[log_id:$logId]")
                    }

                    val insertedUri = insertCalendarEvent(context, calendarId, title, description, dateMs, endMs)
                    if (insertedUri != null) {
                        existingIndex.add(logId, dateMs, title)
                        stats.inserted++
                        if (stats.sampleInserted.size < 5) {
                            val verify = verifyEventExists(context, insertedUri)
                            stats.sampleInserted.add("${fmt.format(Date(dateMs))} $title [$logId] -> $verify")
                        }
                    } else {
                        stats.failed++
                    }
                }
            }
        } catch (e: Exception) {
            stats.error = "${e.javaClass.simpleName}: ${e.message}"
        }
        return stats
    }

    private fun insertCalendarEvent(
        context: Context,
        calendarId: Long,
        title: String,
        description: String,
        startMs: Long,
        endMs: Long
    ): Uri? {
        return try {
            val values = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calendarId)
                put(CalendarContract.Events.TITLE, title)
                put(CalendarContract.Events.DESCRIPTION, description)
                put(CalendarContract.Events.DTSTART, startMs)
                put(CalendarContract.Events.DTEND, endMs)
                put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                put(CalendarContract.Events.AVAILABILITY, CalendarContract.Events.AVAILABILITY_FREE)
            }
            context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
        } catch (_: Exception) {
            null
        }
    }

    private fun verifyEventExists(context: Context, uri: Uri): String {
        return try {
            val projection = arrayOf(
                CalendarContract.Events._ID,
                CalendarContract.Events.CALENDAR_ID,
                CalendarContract.Events.DELETED
            )
            context.contentResolver.query(uri, projection, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val evId = c.getLong(0)
                    val calId = c.getLong(1)
                    val del = c.getInt(2)
                    "OK(ev#$evId,cal#$calId,del=$del)"
                } else {
                    "NIJE_NAĐEN($uri)"
                }
            } ?: "NULL_CURSOR($uri)"
        } catch (e: Exception) {
            "ERR(${e.javaClass.simpleName})"
        }
    }

    private fun lookupContactName(context: Context, phoneNumber: String): String? {
        if (!hasPermission(context, Manifest.permission.READ_CONTACTS)) return null
        if (phoneNumber.isBlank()) return null

        return try {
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
            null
        } catch (_: Exception) {
            null
        }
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
