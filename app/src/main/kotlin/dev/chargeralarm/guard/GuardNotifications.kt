package dev.chargeralarm.guard

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Build
import android.provider.Settings
import dev.chargeralarm.R
import dev.chargeralarm.alarm.AlarmActivity
import dev.chargeralarm.ui.MainActivity

/**
 * Isi semua notifikasi. Tombol berhenti hanya ada jika pengguna mengizinkan alarm dihentikan tanpa
 * membuka kunci, karena tombol di layar kunci bisa ditekan orang lain.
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
        // Nada alarm bawaan HP, supaya tidak tertukar dengan sirene. Volumenya mengikuti volume alarm pengguna.
        val reminder = NotificationChannel(
            CHANNEL_REMINDER,
            context.getString(R.string.remind_when_full),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            setSound(
                Settings.System.DEFAULT_ALARM_ALERT_URI,
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
            )
            enableVibration(true)
        }
        manager.createNotificationChannels(listOf(guard, alarm, reminder))
    }

    fun guarding(percent: Int): Notification =
        builder(CHANNEL_GUARD, context.getString(R.string.notification_guarding, percent))
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

    /** [fullScreen] menampilkan layar alarm di atas layar kunci, dan ikut menyalakan layar HP. */
    fun alarm(fullScreen: Boolean, stoppable: Boolean): Notification =
        builder(CHANNEL_ALARM, context.getString(if (stoppable) R.string.alarm_title else R.string.notification_alarm))
            .setCategory(Notification.CATEGORY_ALARM)
            .setOngoing(true)
            .apply {
                if (stoppable) addAction(stopAction())
                if (fullScreen) setFullScreenIntent(open(AlarmActivity::class.java), true)
            }
            .build()

    private fun stopAction(): Notification.Action {
        val stop = PendingIntent.getService(context, 0, GuardService.stopIntent(context), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Action.Builder(null, context.getString(R.string.stop_alarm), stop).build()
    }

    fun updateGuarding(percent: Int) = manager.notify(ID_GUARD, guarding(percent))

    fun showFull() = manager.notify(
        ID_FULL,
        builder(CHANNEL_GUARD, context.getString(R.string.notification_full)).setAutoCancel(true).build(),
    )

    fun cancelFull() {
        manager.cancel(ID_FULL)
        cancelReminder()
    }

    /** Dibunyikan oleh sistem, jadi tetap terdengar walau penjagaan sudah selesai. Berhenti saat digeser. */
    fun remindFull() {
        val reminder = builder(CHANNEL_REMINDER, context.getString(R.string.battery_full))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setTimeoutAfter(REMINDER_MS)
            .build()
        reminder.flags = reminder.flags or Notification.FLAG_INSISTENT // Mengulang nada sampai notifikasinya hilang.
        manager.notify(ID_REMINDER, reminder)
    }

    fun cancelReminder() = manager.cancel(ID_REMINDER)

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
        private const val ID_REMINDER = 4
        private const val REMINDER_MS = 30_000L
        private const val CHANNEL_GUARD = "guard"
        private const val CHANNEL_ALARM = "alarm"
        private const val CHANNEL_REMINDER = "reminder"
    }
}
