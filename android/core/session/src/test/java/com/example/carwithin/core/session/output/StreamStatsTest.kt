package com.example.carwithin.core.session.output

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class StreamStatsTest {
    @Test
    fun reportMatchesVerifiedMetricFormulasAndWording() {
        val stats = StreamStats()
        stats.begin(0)
        val pending = PendingFrame(
            capturedNs = 1_000_000,
            readyNs = 4_000_000,
            drawStartedNs = 5_000_000,
            queuedNs = 7_000_000,
            fresh = true,
        )
        stats.onQueued(1000, pending)
        assertEquals(1, stats.submitted)
        assertEquals(1, stats.inFlightCount)

        val encoded = stats.onEncoded(1000, 9_000_000)
        assertEquals(pending, encoded)
        assertEquals(0, stats.inFlightCount)
        stats.onSent(30_000, true, 10_000_000, 12_000_000, encoded)

        assertNull(stats.sample(999, -1, 30, 5_000_000))
        val report = checkNotNull(stats.sample(1000, -1, 30, 5_000_000))
        assertEquals(1.0, report.sourceFps, 0.001)
        assertEquals(1.0, report.encodedFps, 0.001)
        assertEquals(1L, report.frames)
        assertEquals(1L, report.packets)
        assertEquals(30_000L, report.bytes)
        assertEquals(2.0, report.conversionMs, 0.0001)
        assertEquals(2.0, report.codecMs, 0.0001)
        assertEquals(1L, report.freshCount)
        assertEquals(3.0, report.sourceMs, 0.0001)
        assertEquals(1.0, report.busMs, 0.0001)
        assertEquals(11.0, report.phoneMs, 0.0001)
        assertEquals(11.0, report.phoneMaxMs, 0.0001)
        assertEquals(2.0, report.sendAvgMs, 0.0001)
        assertEquals(2.0, report.sendMaxMs, 0.0001)
        assertEquals(2.0, report.inputMaxMs, 0.0001)
        assertEquals(0.0, report.outputGapMaxMs, 0.0001)
        assertEquals(5.0, report.sourceMaxReadyGapMs, 0.0001)
        assertEquals(29.296875, report.maxFrameBytesKiB, 0.0001)
        assertEquals(1, report.keyCount)

        assertEquals(
            "发送中 · 来源 1.0 FPS · 编码 1.0 FPS\n累计编码 1 帧 · TCP 1 包 / 29 KiB\n仪表已请求 1 帧",
            StreamStatsFormatter.status(report),
        )
        assertEquals(
            listOf(
                "FPS：来源 1.0 FPS · 编码 1.0 FPS，目标 30 FPS",
                "手机耗时：画面合成+输入准备 2.0 ms/帧，编码提交至输出 2.0 ms/帧，待编码 0 帧（非端到端延迟）",
                "新来源帧：采集转换 3.0 ms，等候编码 1.0 ms，处理开始至发送返回 11.0 / 最大 11.0 ms（1帧；不含仪表显示/空口排队）",
                "封包/发送：平均 2.0 / 最大 2.0 ms/帧",
                "节奏：来源最大间隔 5.0 ms，输出最大间隔 0.0 ms，输入最长 2.0 ms，最大压缩帧 29.3 KiB，关键帧 1（静止补帧间隔会变长）",
            ),
            StreamStatsFormatter.lines(report),
        )
    }

    @Test
    fun secondWindowResetsPerSecondMetricsButKeepsCumulativeCounters() {
        val stats = StreamStats()
        stats.begin(0)
        val first = PendingFrame(1_000_000, 1_000_000, 2_000_000, 4_000_000, fresh = true)
        stats.onQueued(100, first)
        stats.onSent(1000, false, 5_000_000, 6_000_000, stats.onEncoded(100, 4_500_000))
        val firstReport = checkNotNull(stats.sample(1000, -1, 20, 0))
        assertEquals(1L, firstReport.frames)
        assertEquals(1L, firstReport.freshCount)

        // Second window: a non-fresh repeat frame is sent after 2ms; no fresh stats line.
        val secondStartNs = 20_000_000L
        val second = PendingFrame(
            secondStartNs, secondStartNs, secondStartNs, secondStartNs + 1_000_000,
            fresh = false,
        )
        stats.onQueued(200, second)
        val encoded = stats.onEncoded(200, secondStartNs + 3_000_000)
        stats.onSent(2000, false, secondStartNs + 4_000_000, secondStartNs + 6_000_000, encoded)
        val report = checkNotNull(stats.sample(2000, 5, 20, 2_000_000))
        assertEquals(2L, report.frames)
        assertEquals(2L, report.packets)
        assertEquals(3000L, report.bytes)
        assertEquals(0L, report.freshCount)
        assertEquals(0.0, report.sourceMs, 0.0001)
        assertEquals(20.0, report.outputGapMaxMs, 0.0001) // 26ms - 6ms (resets each window)
        assertEquals(0, report.keyCount) // reset after previous window
        assertFalse(StreamStatsFormatter.lines(report).any { it.startsWith("新来源帧：") })
        // sourceFrames updated from freshFrames sample (5) and cumulative counters kept.
        assertEquals(5L, stats.sourceFrames)
        assertEquals(2L, stats.frames)
        assertEquals(2L, stats.packets)

        val reportAfterReset = checkNotNull(stats.sample(5000, -1, 20, 0))
        assertEquals(0, reportAfterReset.keyCount)
        assertEquals(0.0, reportAfterReset.outputGapMaxMs, 0.0001)
    }
}
