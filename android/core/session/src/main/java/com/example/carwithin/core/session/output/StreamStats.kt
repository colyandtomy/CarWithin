package com.example.carwithin.core.session.output

import java.util.Locale

/** Timing snapshot captured when a frame is queued to the encoder. */
data class PendingFrame(
    val capturedNs: Long,
    val readyNs: Long,
    val drawStartedNs: Long,
    val queuedNs: Long,
    val fresh: Boolean,
)

/** Pure metrics snapshot for a 1-second report window; formatting lives in [StreamStatsFormatter]. */
data class StreamStatsReport(
    val sourceFps: Double,
    val encodedFps: Double,
    val fps: Int,
    val frames: Long,
    val packets: Long,
    val bytes: Long,
    val pendingFrames: Int,
    val conversionMs: Double,
    val codecMs: Double,
    val freshCount: Long,
    val sourceMs: Double,
    val busMs: Double,
    val phoneMs: Double,
    val phoneMaxMs: Double,
    val sendAvgMs: Double,
    val sendMaxMs: Double,
    val inputMaxMs: Double,
    val outputGapMaxMs: Double,
    val sourceMaxReadyGapMs: Double,
    val maxFrameBytesKiB: Double,
    val keyCount: Int,
)

/**
 * Accumulates the verified MirrorSession statistics: cumulative packet/frame counters plus
 * per-second timing windows. No Android dependencies, deterministic and unit-testable.
 */
class StreamStats {
    private val inFlight = LinkedHashMap<Long, PendingFrame>()
    var submitted: Int = 0
        private set
    var frames: Long = 0
        private set
    var packets: Long = 0
        private set
    var bytes: Long = 0
        private set
    var sourceFrames: Long = 0
        private set

    private var lastStatsAtMs = 0L
    private var nextStatsAtMs = 0L
    private var lastSourceFrames = 0L
    private var lastEncodedFrames = 0L
    private var conversionNs = 0L
    private var conversionCount = 0L
    private var codecNs = 0L
    private var codecCount = 0L
    private var sourceNs = 0L
    private var busNs = 0L
    private var phoneNs = 0L
    private var phoneMaxNs = 0L
    private var freshCount = 0L
    private var sendNs = 0L
    private var sendMaxNs = 0L
    private var sendCount = 0L
    private var inputMaxNs = 0L
    private var lastOutputNs = 0L
    private var outputGapMaxNs = 0L
    private var keyCount = 0
    private var maxFrameBytes = 0

    val inFlightCount: Int get() = inFlight.size

    fun begin(nowMs: Long) {
        lastStatsAtMs = nowMs
        nextStatsAtMs = nowMs + 1000
    }

    fun onQueued(ptsUs: Long, pending: PendingFrame) {
        val elapsed = pending.queuedNs - pending.drawStartedNs
        conversionNs += elapsed
        conversionCount++
        if (elapsed > inputMaxNs) inputMaxNs = elapsed
        inFlight[ptsUs] = pending
        submitted++
    }

    fun onEncoded(ptsUs: Long, nowNs: Long): PendingFrame? {
        val pending = inFlight.remove(ptsUs)
        if (pending != null) {
            codecNs += nowNs - pending.queuedNs
            codecCount++
        }
        return pending
    }

    fun onSent(size: Int, key: Boolean, sendStartedNs: Long, sentNs: Long, pending: PendingFrame?) {
        packets++
        bytes += size
        frames++
        if (lastOutputNs > 0) {
            val gap = sentNs - lastOutputNs
            if (gap > outputGapMaxNs) outputGapMaxNs = gap
        }
        lastOutputNs = sentNs
        if (size > maxFrameBytes) maxFrameBytes = size
        if (key) keyCount++
        val sendElapsed = sentNs - sendStartedNs
        sendNs += sendElapsed
        if (sendElapsed > sendMaxNs) sendMaxNs = sendElapsed
        sendCount++
        if (pending != null && pending.fresh) {
            sourceNs += maxOf(0L, pending.readyNs - pending.capturedNs)
            busNs += maxOf(0L, pending.drawStartedNs - pending.readyNs)
            val age = maxOf(0L, sentNs - pending.capturedNs)
            phoneNs += age
            if (age > phoneMaxNs) phoneMaxNs = age
            freshCount++
        }
    }

    /** Updates source FPS and returns a report once per second, resetting the window metrics. */
    fun sample(nowMs: Long, sourceFreshFrames: Long, fps: Int, sourceMaxReadyGapNs: Long): StreamStatsReport? {
        sourceFrames = maxOf(sourceFrames, if (sourceFreshFrames < 0) submitted.toLong() else sourceFreshFrames)
        if (nowMs < nextStatsAtMs) return null
        val elapsed = maxOf(1L, nowMs - lastStatsAtMs)
        val report = StreamStatsReport(
            sourceFps = (sourceFrames - lastSourceFrames) * 1000.0 / elapsed,
            encodedFps = (frames - lastEncodedFrames) * 1000.0 / elapsed,
            fps = fps,
            frames = frames,
            packets = packets,
            bytes = bytes,
            pendingFrames = inFlight.size,
            conversionMs = conversionNs / 1e6 / maxOf(1L, conversionCount),
            codecMs = codecNs / 1e6 / maxOf(1L, codecCount),
            freshCount = freshCount,
            sourceMs = sourceNs / 1e6 / maxOf(1L, freshCount),
            busMs = busNs / 1e6 / maxOf(1L, freshCount),
            phoneMs = phoneNs / 1e6 / maxOf(1L, freshCount),
            phoneMaxMs = phoneMaxNs / 1e6,
            sendAvgMs = sendNs / 1e6 / maxOf(1L, sendCount),
            sendMaxMs = sendMaxNs / 1e6,
            inputMaxMs = inputMaxNs / 1e6,
            outputGapMaxMs = outputGapMaxNs / 1e6,
            sourceMaxReadyGapMs = sourceMaxReadyGapNs / 1e6,
            maxFrameBytesKiB = maxFrameBytes / 1024.0,
            keyCount = keyCount,
        )
        inputMaxNs = 0
        outputGapMaxNs = 0
        keyCount = 0
        maxFrameBytes = 0
        sourceNs = 0
        busNs = 0
        phoneNs = 0
        phoneMaxNs = 0
        freshCount = 0
        sendNs = 0
        sendMaxNs = 0
        sendCount = 0
        conversionNs = 0
        conversionCount = 0
        codecNs = 0
        codecCount = 0
        lastStatsAtMs = nowMs
        lastSourceFrames = sourceFrames
        lastEncodedFrames = frames
        nextStatsAtMs = nowMs + 1000
        return report
    }
}

/** Preserves the exact status/log wording of the verified output session. */
object StreamStatsFormatter {
    private fun rates(report: StreamStatsReport): String =
        String.format(Locale.US, "来源 %.1f FPS · 编码 %.1f FPS", report.sourceFps, report.encodedFps)

    fun status(report: StreamStatsReport): String =
        "发送中 · " + rates(report) +
            "\n累计编码 ${report.frames} 帧 · TCP ${report.packets} 包 / ${report.bytes / 1024} KiB" +
            "\n仪表已请求 ${report.packets} 帧"

    fun lines(report: StreamStatsReport): List<String> = buildList {
        add("FPS：" + rates(report) + "，目标 " + report.fps + " FPS")
        add(
            String.format(
                Locale.US,
                "手机耗时：画面合成+输入准备 %.1f ms/帧，编码提交至输出 %.1f ms/帧，待编码 %d 帧（非端到端延迟）",
                report.conversionMs, report.codecMs, report.pendingFrames,
            )
        )
        if (report.freshCount > 0) {
            add(
                String.format(
                    Locale.US,
                    "新来源帧：采集转换 %.1f ms，等候编码 %.1f ms，处理开始至发送返回 %.1f / 最大 %.1f ms（%d帧；不含仪表显示/空口排队）",
                    report.sourceMs, report.busMs, report.phoneMs, report.phoneMaxMs, report.freshCount,
                )
            )
        }
        add(
            String.format(
                Locale.US,
                "封包/发送：平均 %.1f / 最大 %.1f ms/帧",
                report.sendAvgMs, report.sendMaxMs,
            )
        )
        add(
            String.format(
                Locale.US,
                "节奏：来源最大间隔 %.1f ms，输出最大间隔 %.1f ms，输入最长 %.1f ms，最大压缩帧 %.1f KiB，关键帧 %d（静止补帧间隔会变长）",
                report.sourceMaxReadyGapMs, report.outputGapMaxMs, report.inputMaxMs,
                report.maxFrameBytesKiB, report.keyCount,
            )
        )
    }
}
