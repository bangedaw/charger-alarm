package dev.chargeralarm.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

data class VendorScreen(val packageName: String, val className: String)

/**
 * Halaman izin background milik tiap merek. Halaman ini tidak didokumentasikan dan bisa berubah
 * antar versi, jadi [open] mencobanya satu per satu dan selalu punya cadangan.
 */
object VendorSettings {
    private val xiaomi = listOf(
        VendorScreen("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
    )
    private val oppo = listOf(
        VendorScreen("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
        VendorScreen("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
        VendorScreen("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
    )
    private val vivo = listOf(
        VendorScreen("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
        VendorScreen("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
    )
    private val huawei = listOf(
        VendorScreen("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
        VendorScreen("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
    )
    private val samsung = listOf(
        VendorScreen("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
        VendorScreen("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"),
    )
    private val asus = listOf(
        VendorScreen("com.asus.mobilemanager", "com.asus.mobilemanager.autostart.AutoStartActivity"),
    )
    private val transsion = listOf(
        VendorScreen("com.transsion.phonemanager", "com.itel.autobootmanager.activity.AutoBootMgrActivity"),
    )

    private val screensByBrand = mapOf(
        "xiaomi" to xiaomi, "redmi" to xiaomi, "poco" to xiaomi,
        "oppo" to oppo, "realme" to oppo, "oneplus" to oppo,
        "vivo" to vivo,
        "huawei" to huawei, "honor" to huawei,
        "samsung" to samsung,
        "asus" to asus,
        "infinix" to transsion, "tecno" to transsion, "itel" to transsion,
    )

    fun screensFor(manufacturer: String): List<VendorScreen> {
        val name = manufacturer.lowercase()
        return screensByBrand.entries.firstOrNull { (brand, _) -> name.startsWith(brand) }?.value.orEmpty()
    }

    fun open(activity: Activity) {
        val vendorIntents = screensFor(Build.MANUFACTURER).map {
            Intent().setComponent(ComponentName(it.packageName, it.className))
        }
        val appInfo = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", activity.packageName, null),
        )
        for (intent in vendorIntents + appInfo) {
            try {
                activity.startActivity(intent)
                return
            } catch (e: ActivityNotFoundException) {
                continue
            } catch (e: SecurityException) {
                continue
            }
        }
    }
}
