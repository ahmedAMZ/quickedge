package com.quickedge

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Prefs.raw().getBoolean(Prefs.ENABLED, false)) {
            ContextCompat.startForegroundService(context, Intent(context, EdgeService::class.java))
        }
    }
}
