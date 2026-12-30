package dev.chargeralarm.guard

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import dev.chargeralarm.R
import dev.chargeralarm.alarm.AlarmActivity
import dev.chargeralarm.ui.MainActivity

/**
 * Isi semua notifikasi. Tidak ada yang punya tombol berhenti, karena tombol di layar kunci
 * bisa ditekan orang lain.
 */
class GuardNotifications(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    fun createChannels() {
        val guard = NotificationChannel(
            CHANNEL_GUARD,
            context.getString(R.string.channel_guard),
            NotificationManager.IMPORTANCE_LOW,
        ).apply { setShowBadge(false) }
        // Tanpa suara, karena suara alarm diputar oleh AlarmPlayer.
        val alarm = NotificationChannel(
            CHANNEL_ALARM,
            context.getString(R.string.channel_alarm),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply { setSound(null, null) }
        manager.createNotificationChannels(listOf(guard, alarm))
    }

    fun guarding(percent: Int): Notification =
        builder(CHANNEL_GUARD, context.getString(R.string.notification_guarding, percent))
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

    /** [fullScreen] menampilkan layar alarm di atas layar kunci, dan ikut menyalakan layar HP. */
    fun alarm(fullScreen: Boolean): Notification =
        builder(CHANNEL_ALARM, context.getString(R.string.notification_alarm))
            .setCategory(Notification.CATEGORY_ALARM)
            .setOngoing(true)
            .apply { if (fullScreen) setFullScreenIntent(open(AlarmActivity::class.java), true) }
            .build()

    fun updateGuarding(percent: Int) = manager.notify(ID_GUARD, guarding(percent))

    fun showFull() = manager.notify(
        ID_FULL,
        builder(CHANNEL_GUARD, context.getString(R.string.notification_full)).setAutoCancel(true).build(),
    )

    fun cancelFull() = manager.cancel(ID_FULL)

    private fun builder(channel: String, text: String): Notification.Builder =
        Notification.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_guard)
            .setContentTitle(text)
            .setContentIntent(open(MainActivity::class.java))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setShowWhen(false)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                }
            }

    private fun open(activity: Class<*>): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, activity).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val ID_GUARD = 1
        const val ID_ALARM = 2
        private const val ID_FULL = 3
        private const val CHANNEL_GUARD = "guard"
        private const val CHANNEL_ALARM = "alarm"
    }
}
