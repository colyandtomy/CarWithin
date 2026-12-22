package com.example.carwithin.core.platform.host

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import com.example.carwithin.core.model.host.CarLifeHostCatalog
import com.example.carwithin.core.model.host.CarLifeHostId
import com.example.carwithin.core.model.host.HostSpec

class AndroidHostDetector(private val activity: Activity) {
    @Suppress("DEPRECATION")
    fun installed(): List<HostSpec> = CarLifeHostCatalog.installed { name ->
        try {
            activity.packageManager.getPackageInfo(name, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    fun honorAdapterNeedsSeparateHost(): Boolean = CarLifeHostCatalog.honorAdapterNeedsSeparateHost { name ->
        runCatching { activity.packageManager.getPackageInfo(name, 0) }.isSuccess
    }
}

/** Host entry points adapted from verified contributions #118 and #92; messages are unchanged. */
class AndroidHostLauncher(
    private val activity: Activity,
    private val log: (String) -> Unit,
) {
    fun launch(host: HostSpec) {
        fun open(intent: Intent?): Boolean =
            intent != null && runCatching { activity.startActivity(intent) }.isSuccess

        fun action(name: String): Boolean =
            open(Intent(name).setPackage(host.packageName))

        fun component(name: String): Boolean =
            open(Intent().setComponent(ComponentName(host.packageName, name)))

        fun menu(): Boolean =
            open(activity.packageManager.getLaunchIntentForPackage(host.packageName))

        when (host.id) {
            CarLifeHostId.OPPO -> {
                if (component("com.oplus.ocar.CarlifeActivity")) return
                if (menu()) log("已打开 OPPO Car+，请进入 CarLife 连接界面")
                else log("请手动打开 OPPO Car+ 的 CarLife 连接界面")
            }
            CarLifeHostId.XIAOMI -> {
                // Verified on HyperOS (CarWith 4.0.23): the wireless CarLife UI is exported as
                // CarlifeAdbActivity. Older builds expose UCAR_CONNECT_SETTINGS (Bluetooth pairing).
                val opened = component("com.miui.carlink.castfwk.usb.CarlifeAdbActivity") ||
                    action("miui.intent.action.UCAR_CONNECT_SETTINGS") ||
                    component("com.carwith.launcher.settings.phone.UCarScreenSettingsActivity") ||
                    menu()
                if (opened) {
                    log("已打开小米 CarWith，请进入百度 CarLife 无线连接")
                } else {
                    log("请手动打开小米 CarWith 的百度 CarLife 无线连接")
                }
            }
            CarLifeHostId.VIVO_JOVI -> {
                val opened = action("vivo.carlauncher.intent.action.CARLIFE_WLAN") ||
                    component("com.vivo.connectguide.activity.connect.CarLifeWlanConnectActivity") ||
                    action("vivo.carlauncher.intent.action.WIRELESS_CONNECT_GUIDE")
                if (opened) {
                    log("已打开 vivo Jovi InCar，请连接蓝牙设备并点击「开始连接」")
                } else {
                    log("请在 vivo 智能车载中手动打开无线连接")
                }
            }
            CarLifeHostId.HONOR -> {
                menu()
                log("请先连接蓝牙设备，再在荣耀车联中打开「无线 WLAN 连接」并点击「开始连接」")
            }
            CarLifeHostId.BAIDU_CARLIFE -> {
                if (component("com.baidu.carlife.CarlifeActivity") || menu()) {
                    log("已打开百度 CarLife+，等待本机连接")
                } else {
                    log("请手动打开百度 CarLife+，再返回 CarWithin")
                }
            }
        }
    }
}
