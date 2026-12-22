package com.example.carwithin.core.platform.navigation

import android.app.Activity
import android.app.ActivityManager
import android.app.ActivityOptions
import android.content.Intent
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.view.Display
import com.example.carwithin.core.platform.system.PowerPolicy
import kotlinx.coroutines.delay

class DisplayTargetFinder(private val activity: Activity) {
    fun find(width: Int, height: Int): Display? {
        val displays = activity.getSystemService(DisplayManager::class.java) ?: return null
        return displays.displays.singleOrNull {
            it.name in CAR_DISPLAYS &&
                it.mode.physicalWidth == width && it.mode.physicalHeight == height
        }
    }

    private companion object {
        // OPPO Car+ uses Mirage_car_display; Xiaomi CarWith uses com.miui.carlink.
        val CAR_DISPLAYS = setOf("Mirage_car_display", "com.miui.carlink")
    }
}

/** Opens/warms the phone Amap task on the car display; preserves the verified retry/messages. */
class AmapNavigator(
    private val activity: Activity,
    private val fullAmapEnabled: () -> Boolean,
    private val isXiaomiHost: () -> Boolean,
    private val pictureReady: () -> Boolean,
    private val log: (String) -> Unit,
) {
    private val finder = DisplayTargetFinder(activity)

    fun warmUpForXiaomi() {
        val amap = activity.packageManager.getLaunchIntentForPackage("com.autonavi.minimap")
            ?.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION
            ) ?: return
        val self = Intent(activity, activity.javaClass)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION
            )
        runCatching { activity.startActivities(arrayOf(amap, self)) }
    }

    suspend fun openFullMap(width: Int, height: Int, resumeExisting: Boolean = false) {
        if (Build.VERSION.SDK_INT < 29 || !fullAmapEnabled()) return
        val amap = if (resumeExisting || isXiaomiHost()) {
            // The regular launcher brings the map task forward without ending current guidance.
            activity.packageManager.getLaunchIntentForPackage("com.autonavi.minimap")
                ?.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED) ?: return
        } else {
            Intent(Intent.ACTION_VIEW, Uri.parse("androidamap://rootmap?sourceApplication=CarWithin"))
                .setPackage("com.autonavi.minimap").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (amap.resolveActivity(activity.packageManager) == null) return
        val tasks = activity.getSystemService(ActivityManager::class.java) ?: return
        repeat(8) {
            if (!fullAmapEnabled() || !pictureReady()) return
            val target = finder.find(width, height)
            if (target != null) {
                val id = target.displayId
                val opened = runCatching {
                    check(tasks.isActivityStartAllowedOnDisplay(activity, id, amap))
                    activity.startActivity(amap, ActivityOptions.makeBasic().setLaunchDisplayId(id).toBundle())
                }.isSuccess
                log(when {
                    !opened -> "系统暂未允许在车机显示屏打开高德手机版"
                    resumeExisting -> "已在车机画面打开高德手机版"
                    else -> "已打开高德手机版 · 搜索目的地后选骑行 → 电动车，或摩托车"
                })
                return
            }
            delay(250)
        }
        log("未识别到与 CarLife 画面匹配的车机显示屏")
    }

    fun isUnrestricted(): Boolean = PowerPolicy(activity).isUnrestricted()

    fun openAppDetails() {
        runCatching {
            activity.startActivity(
                Intent(
                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", activity.packageName, null),
                )
            )
        }
    }
}
