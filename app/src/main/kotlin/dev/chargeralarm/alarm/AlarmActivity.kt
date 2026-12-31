package dev.chargeralarm.alarm

import android.app.Activity
import android.app.KeyguardManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import dev.chargeralarm.R
import dev.chargeralarm.guard.GuardPrefs
import dev.chargeralarm.guard.GuardService
import dev.chargeralarm.guard.GuardState

/**
 * Layar yang tampil di atas layar kunci saat alarm berbunyi. Bunyi alarm tidak bergantung pada
 * layar ini, jadi menutupnya tidak menghentikan apa pun.
 */
class AlarmActivity : Activity() {
    private lateinit var prefs: GuardPrefs
    private lateinit var keyguard: KeyguardManager
    private var prefsObserver: AutoCloseable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = GuardPrefs(this)
        keyguard = getSystemService(KeyguardManager::class.java)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) {
            // Versi yang lebih baru memakai atribut showWhenLocked dan turnScreenOn di manifest.
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        setContentView(R.layout.activity_alarm)
        prefsObserver = prefs.observe(::finishIfAlarmStopped)
        finishIfAlarmStopped()
    }

    override fun onResume() {
        super.onResume()
        val button = findViewById<Button>(R.id.alarm_button)
        val mustUnlock = keyguard.isKeyguardLocked && !prefs.stopWhileLocked
        findViewById<View>(R.id.alarm_text).visibility = if (mustUnlock) View.VISIBLE else View.GONE
        if (mustUnlock) {
            button.setText(R.string.unlock)
            button.setOnClickListener { keyguard.requestDismissKeyguard(this, null) }
        } else {
            button.setText(R.string.stop_alarm)
            button.setOnClickListener { GuardService.stop(this) }
        }
    }

    override fun onDestroy() {
        prefsObserver?.close()
        super.onDestroy()
    }

    /** Menahan tombol volume, supaya alarm tidak bisa dikecilkan dari layar ini. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean = when (event.keyCode) {
        KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE -> true
        else -> super.dispatchKeyEvent(event)
    }

    private fun finishIfAlarmStopped() {
        if (prefs.state != GuardState.ALARMING) finish()
    }
}
