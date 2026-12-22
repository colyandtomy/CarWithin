package com.example.carwithin.core.session.port

import com.example.carwithin.core.model.profile.CanvasSize

/** Appends an already formatted log line (logcat + rotating file). */
fun interface LogWriter {
    fun write(line: String)
}

/** Wall-clock and monotonic time, injectable for tests. */
interface Clock {
    fun wallTimeMs(): Long
    fun elapsedMs(): Long

    /** Monotonic nanosecond clock used for frame timing; defaults to millisecond resolution. */
    fun elapsedNs(): Long = elapsedMs() * 1_000_000L
}

fun interface Cancellable {
    fun cancel()
}

/** Delayed callbacks. Production posts to a timer thread; tests advance virtual time. */
interface Scheduler {
    fun postDelayed(delayMs: Long, action: () -> Unit): Cancellable
}

/** Logical phone display size used to resolve proportional canvases. */
interface ScreenMetrics {
    fun size(): CanvasSize
}

/** Checked synchronously by the UI layer before dispatching scan actions. */
interface PermissionStatus {
    fun hasWifiPermission(): Boolean
    fun hasFineLocation(): Boolean
}

/** Starts/keeps the foreground service notification while a session is active. */
interface ForegroundSession {
    fun ensureRunning()
    fun releaseIfIdle()
}

/** Device/build facts needed by the engine without importing android.os.Build. */
interface DeviceInfo {
    val sdkInt: Int
    val manufacturer: String
    fun isIgnoringBatteryOptimizations(): Boolean
}
