package com.kormax.observemodedemo.scan

import android.Manifest.permission.POST_NOTIFICATIONS
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import androidx.core.app.NotificationCompat
import com.kormax.observemodedemo.MainActivity
import com.kormax.observemodedemo.PollingLoopEvent
import com.kormax.observemodedemo.R
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Notification of a background scan that is in progress. */
class ScanNotification(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    fun show(scan: Scan, scanTimeout: Duration) {
        if (context.checkSelfPermission(POST_NOTIFICATIONS) != PERMISSION_GRANTED) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.settings_section_background),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
        val frameCount = scan.events.count { it is PollingLoopEvent && !it.isFieldEvent }
        manager.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_nfc)
                .setContentTitle(context.getString(R.string.notification_scan_title))
                .setContentText(
                    context.resources.getQuantityString(
                        R.plurals.scan_frame_count,
                        frameCount,
                        frameCount,
                    ),
                )
                .setContentIntent(
                    PendingIntent.getActivity(
                        context,
                        0,
                        Intent(context, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                        PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                // The process may be frozen before it can cancel the notification.
                .setTimeoutAfter((scanTimeout + 5.seconds).inWholeMilliseconds)
                .build(),
        )
    }

    fun cancel() = manager.cancel(NOTIFICATION_ID)

    private companion object {
        const val CHANNEL_ID = "background_scan"
        const val NOTIFICATION_ID = 1
    }
}
