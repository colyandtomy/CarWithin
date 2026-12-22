package com.example.carwithin.core.platform.system

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.WindowManager
import com.example.carwithin.core.model.profile.CanvasSize
import com.example.carwithin.core.session.port.Cancellable
import com.example.carwithin.core.session.port.Clock
import com.example.carwithin.core.session.port.DeviceInfo
import com.example.carwithin.core.session.port.PermissionStatus
import com.example.carwithin.core.session.port.Scheduler
import com.example.carwithin.core.session.port.ScreenMetrics

class AndroidClock : Clock {
    override fun wallTimeMs(): Long = System.currentTimeMillis()
    override fun elapsedMs(): Long = SystemClock.elapsedRealtime()
    override fun elapsedNs(): Long = SystemClock.elapsedRealtimeNanos()
}

class AndroidScheduler(
    private val handler: Handler = Handler(Looper.getMainLooper()),
) : Scheduler {
    override fun postDelayed(delayMs: Long, action: () -> Unit): Cancellable {
        val runnable = Runnable { action() }
        handler.postDelayed(runnable, delayMs)
        return Cancellable { handler.removeCallbacks(runnable) }
    }
}

class AndroidScreenMetrics(private val context: Context) : ScreenMetrics {
    override fun size(): CanvasSize {
        val wm = context.getSystemService(WindowManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
            val bounds = wm.maximumWindowMetrics.bounds
            if (bounds.width() > 0 && bounds.height() > 0) {
                return bounds.width() to bounds.height()
            }
        }
        val dm = context.resources.displayMetrics
        return dm.widthPixels.coerceAtLeast(1) to dm.heightPixels.coerceAtLeast(1)
    }
}

class AndroidPermissionStatus(private val context: Context) : PermissionStatus {
    override fun hasWifiPermission(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= 33) {
            android.Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            android.Manifest.permission.ACCESS_FINE_LOCATION
        }
        return context.checkSelfPermission(permission) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    override fun hasFineLocation(): Boolean =
        context.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
}

/** HyperOS freezes apps a few seconds after screen off unless their battery policy is unrestricted. */
class PowerPolicy(private val context: Context) {
    fun isUnrestricted(): Boolean =
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true
}

class AndroidDeviceInfo(private val context: Context) : DeviceInfo {
    private val power = PowerPolicy(context)
    override val sdkInt: Int get() = Build.VERSION.SDK_INT
    override val manufacturer: String get() = Build.MANUFACTURER
    override fun isIgnoringBatteryOptimizations(): Boolean = power.isUnrestricted()
}
