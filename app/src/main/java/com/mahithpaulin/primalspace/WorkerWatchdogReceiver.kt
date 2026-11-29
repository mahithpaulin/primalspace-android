package com.mahithpaulin.primalspace

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class WorkerWatchdogReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action
        val reason = when (action) {
            Intent.ACTION_BOOT_COMPLETED -> "device boot"
            Intent.ACTION_MY_PACKAGE_REPLACED -> "app updated"
            ACTION_CHECK -> "scheduled check"
            else -> "watchdog"
        }
        WorkerWatchdog.ensureRunning(context, reason)
    }

    companion object {
        const val ACTION_CHECK = "com.mahithpaulin.primalspace.WATCHDOG_CHECK"
    }
}
