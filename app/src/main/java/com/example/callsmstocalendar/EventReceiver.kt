package com.example.callsmstocalendar

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.TelephonyManager

class EventReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val prefs = PrefsManager(context)
        if (!prefs.autoSyncEnabled) return

        when (intent.action) {
            TelephonyManager.ACTION_PHONE_STATE_CHANGED -> {
                val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
                if (state == TelephonyManager.EXTRA_STATE_IDLE) {
                    // Wait 3s so Android writes the call record to CallLog first
                    SyncWorker.enqueueDelayed(context, 3L)
                }
            }
            Telephony.Sms.Intents.SMS_RECEIVED_ACTION -> {
                SyncWorker.enqueueDelayed(context, 3L)
            }
            Intent.ACTION_BOOT_COMPLETED -> {
                SyncWorker.schedulePeriodic(context)
                SyncWorker.enqueueDelayed(context, 5L)
            }
            Intent.ACTION_USER_PRESENT -> {
                // Catch-up on unlock in case MagicOS killed background triggers
                SyncWorker.enqueueDelayed(context, 2L)
            }
        }
    }
}
