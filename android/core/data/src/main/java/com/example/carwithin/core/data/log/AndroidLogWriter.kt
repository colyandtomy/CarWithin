package com.example.carwithin.core.data.log

import android.util.Log
import com.example.carwithin.core.session.port.LogWriter
import java.io.File
import java.io.IOException

/**
 * Writes formatted lines to Logcat (tag "CarWithin") and filesDir/carwithin.log.
 * The log rotates to the last 500 lines once it exceeds 512 KiB, matching the
 * verified implementation.
 */
class AndroidLogWriter(
    private val filesDir: File,
    private val logcat: (String) -> Unit = { Log.i("CarWithin", it) },
) : LogWriter {
    private val lock = Any()

    override fun write(line: String) {
        logcat(line)
        synchronized(lock) {
            try {
                val file = File(filesDir, LOG_FILE)
                if (file.exists() && file.length() > MAX_BYTES) {
                    val tail = file.readLines().takeLast(KEEP_LINES).joinToString("\n") + "\n"
                    file.writeText(tail)
                }
                file.appendText(line + "\n")
            } catch (_: IOException) {
                // Logging must never break projection.
            }
        }
    }

    companion object {
        const val LOG_FILE = "carwithin.log"
        const val MAX_BYTES = 512L * 1024
        const val KEEP_LINES = 500
    }
}
