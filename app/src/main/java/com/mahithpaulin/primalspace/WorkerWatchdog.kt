package com.mahithpaulin.primalspace

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock

object WorkerWatchdog {
    private const val STALE_MS = 150_000L
    private const val INTERVAL_MS = 180_000L
    private const val REQUEST_CODE = 4711

    fun shouldRun(prefs: Prefs): Boolean {
        return prefs.computeEnabled && prefs.computeMode != "off"
    }

    fun isAlive(prefs: Prefs): Boolean {
        val beat = prefs.workerBeatAt
        if (beat <= 0L) return false
        return System.currentTimeMillis() - beat < STALE_MS
    }

    fun state(prefs: Prefs): String {
        if (!shouldRun(prefs)) return "off"
        return if (isAlive(prefs)) "running" else "stopped"
    }

    fun ensureRunning(context: Context, reason: String): Boolean {
        val prefs = Prefs(context)
        if (!shouldRun(prefs)) return false
        if (!prefs.isRegistered()) return false
        if (isAlive(prefs)) return false
        return start(context, reason)
    }

    fun start(context: Context, reason: String): Boolean {
        val prefs = Prefs(context)
        if (!shouldRun(prefs)) return false
        return try {
            val intent = Intent(context, WorkerService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            prefs.workerStartedAt = System.currentTimeMillis()
            prefs.workerRestarts = prefs.workerRestarts + 1
            prefs.workerRestartReason = reason
            android.util.Log.i("PrimalSpace", "watchdog: worker start ($reason)")
            true
        } catch (error: Exception) {
            android.util.Log.e("PrimalSpace", "watchdog: worker start failed", error)
            false
        }
    }

    fun schedule(context: Context) {
        try {
            val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pending = pendingIntent(context)
            manager.setInexactRepeating(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + INTERVAL_MS,
                INTERVAL_MS,
                pending,
            )
        } catch (error: Exception) {
            android.util.Log.w("PrimalSpace", "watchdog: schedule failed: ${error.message}")
        }
    }

    fun cancel(context: Context) {
        try {
            val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            manager.cancel(pendingIntent(context))
        } catch (_: Exception) {
        }
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, WorkerWatchdogReceiver::class.java).setAction(WorkerWatchdogReceiver.ACTION_CHECK)
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, REQUEST_CODE, intent, flags)
    }
}
