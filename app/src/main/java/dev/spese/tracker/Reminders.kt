package dev.spese.tracker

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.work.*
import java.util.Calendar
import java.util.concurrent.TimeUnit

object Reminders {
    private val slots = listOf(13 to 30, 20 to 30) // reminder times (hour to minute)

    fun scheduleNext(ctx: Context, policy: ExistingWorkPolicy) {
        val now = Calendar.getInstance()
        val next = slots.map { (h, m) ->
            Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= now.timeInMillis + 60_000) add(Calendar.DAY_OF_MONTH, 1)
            }
        }.minBy { it.timeInMillis }
        val req = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(next.timeInMillis - now.timeInMillis, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("reminder", policy, req)
    }

    fun cancel(ctx: Context) = WorkManager.getInstance(ctx).cancelUniqueWork("reminder")
}

class ReminderWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        if (!Prefs.remindersOn(ctx)) return Result.success()
        when ((ctx as SpeseApp).storage.value) {
            StorageState.LOADING -> return Result.retry()
            StorageState.LEGACY, StorageState.ERROR -> return Result.failure()
            StorageState.READY -> Unit
        }
        // Smart reminder: stay quiet if a cash expense was logged recently.
        val last = (ctx as SpeseApp).db.dao().lastCash() ?: 0L
        if (System.currentTimeMillis() - last > 4 * 3600_000L) notify(ctx)
        Reminders.scheduleNext(ctx, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }

    private fun notify(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("cash", ctx.getString(R.string.notification_channel), NotificationManager.IMPORTANCE_DEFAULT))
        val pi = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(ctx, "cash")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(ctx.getString(R.string.notification_title))
            .setContentText(ctx.getString(R.string.notification_detail))
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        nm.notify(1, n)
    }
}
