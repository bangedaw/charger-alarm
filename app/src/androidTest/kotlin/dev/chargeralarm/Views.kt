package dev.chargeralarm

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage

/** Membaca dan menekan tampilan seperti pengguna, berdasarkan teks yang terlihat. */
object Views {
    private fun visibleTexts(view: View): Sequence<TextView> = sequence {
        if (view.visibility != View.VISIBLE) return@sequence
        if (view is TextView) yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(visibleTexts(view.getChildAt(i)))
    }

    private fun <T> onMain(block: () -> T): T {
        var result: Result<T>? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    fun textsIn(activity: Activity): List<String> =
        onMain { visibleTexts(activity.window.decorView).map { it.text.toString() }.toList() }

    fun shows(activity: Activity, text: String) = text in textsIn(activity)

    /** Menekan tampilan berteks [text], atau induk terdekat yang bisa ditekan. */
    fun click(activity: Activity, text: String) = onMain {
        val view = visibleTexts(activity.window.decorView).firstOrNull { it.text.toString() == text }
            ?: throw AssertionError("Tidak ada teks \"$text\"")
        generateSequence<View>(view) { it.parent as? View }.first { it.isClickable }.performClick()
    }

    inline fun <reified T : Activity> resumed(): T? = resumedActivities().filterIsInstance<T>().firstOrNull()

    fun resumedActivities(): List<Activity> =
        onMain { ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).toList() }
}
