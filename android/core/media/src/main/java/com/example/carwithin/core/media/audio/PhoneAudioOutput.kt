package com.example.carwithin.core.media.audio

import android.media.AudioDeviceInfo
import android.media.AudioTrack
import android.os.Process
import android.util.Log
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

/** AudioTrack backpressure stays off the CarLife socket thread. */
internal class PhoneAudioOutput(
    private val track: AudioTrack,
    bytesPerSecond: Int,
    private val bufferBytes: Int,
) : AutoCloseable {
    private val queue = ArrayBlockingQueue<ByteArray>(32)
    private val prebufferTarget =
        minOf(maxOf(1, (bytesPerSecond * 150L / 1000L).toInt()), maxOf(1, bufferBytes / 2))

    @Volatile
    private var closed = false

    @Volatile
    private var finishing = false
    val isClosed: Boolean get() = closed || finishing
    private val worker = Thread({ play() }, "CarWithin phone audio").apply { start() }

    fun finish() {
        if (!isClosed) {
            finishing = true
            queue.offer(ByteArray(0))
        }
    }

    fun route(device: AudioDeviceInfo?) {
        if (!closed) runCatching { track.setPreferredDevice(device) }
    }

    fun send(pcm: ByteArray) {
        if (closed) return
        if (!queue.offer(pcm)) {
            queue.poll()
            queue.offer(pcm)
        }
    }

    private fun play() {
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO) }
        try {
            var lastRoute = -1
            var playing = false
            var buffered = 0
            while (!closed) {
                if (finishing && queue.isEmpty()) {
                    if (!playing && buffered > 0) track.play()
                    if (playing || buffered > 0) track.stop()
                    return
                }
                val frame = if (playing) {
                    queue.poll(250, TimeUnit.MILLISECONDS)
                } else if (buffered > 0) {
                    queue.poll(120, TimeUnit.MILLISECONDS)
                } else {
                    queue.take()
                }
                if (frame == null) {
                    if (playing) {
                        // Upstream stopped sending frames without an explicit stop message; stop cleanly
                        // so queued audio finishes playing without AudioFlinger spinning in ACTIVE underrun.
                        track.stop()
                        playing = false
                        buffered = 0
                    } else if (buffered > 0) {
                        track.play()
                        playing = true
                    }
                    continue
                }
                if (frame.isEmpty()) continue
                if (!playing && buffered + frame.size >= bufferBytes) {
                    track.play()
                    playing = true
                }
                var written = 0
                while (!closed && written < frame.size) {
                    val count = track.write(frame, written, frame.size - written, AudioTrack.WRITE_BLOCKING)
                    if (count <= 0) {
                        if (!closed) Log.w("CarWithinAudio", "手机 AudioTrack 写入失败: $count")
                        return
                    }
                    written += count
                }
                if (closed) return
                if (!playing) {
                    buffered += written
                    if (buffered >= prebufferTarget) {
                        track.play()
                        playing = true
                    }
                }
                val route = track.routedDevice?.type ?: -1
                if (route != lastRoute) {
                    lastRoute = route
                    Log.i("CarWithinAudio", "手机音频路由类型 $route，写入 $written / ${frame.size} 字节")
                }
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } catch (failure: IllegalStateException) {
            if (!closed) Log.w("CarWithinAudio", "手机音频输出异常", failure)
        } finally {
            closed = true
            track.release()
        }
    }

    override fun close() {
        closed = true
        // Pausing unblocks a pending blocking write before the worker releases the track.
        runCatching { track.pause() }
        worker.interrupt()
    }
}
