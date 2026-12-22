package com.example.carwithin.core.session.output

import com.example.carwithin.core.model.profile.StreamProfile
import com.example.carwithin.core.protocol.port.OutputTransport
import com.example.carwithin.core.protocol.port.OutputTransportFactory
import com.example.carwithin.core.protocol.port.OutputTransportListener
import com.example.carwithin.core.protocol.route.InstrumentRoute
import com.example.carwithin.core.session.port.Clock
import com.example.carwithin.core.session.port.EncoderFactory
import com.example.carwithin.core.session.port.FrameSource
import java.util.concurrent.Executor

sealed interface OutputEvent {
    val token: Long
    data class Geometry(override val token: Long, val width: Int, val height: Int) : OutputEvent
    data class Status(override val token: Long, val text: String) : OutputEvent
    data class Log(override val token: Long, val message: String) : OutputEvent
    data class Acknowledged(override val token: Long, val elapsedMs: Long) : OutputEvent
    data class TransportLost(override val token: Long, val reason: String) : OutputEvent
    data class Finished(override val token: Long, val message: String) : OutputEvent
    data class Stats(override val token: Long, val report: StreamStatsReport) : OutputEvent
}

fun interface OutputHandle {
    fun stop()
}

fun interface OutputSessionFactory {
    fun start(
        token: Long,
        route: InstrumentRoute,
        profile: StreamProfile,
        source: FrameSource,
        onEvent: (OutputEvent) -> Unit,
    ): OutputHandle
}

/**
 * Builds and runs one [OutputSessionRunner] on the output executor and converts its callbacks
 * into token-tagged [OutputEvent]s. Statistic log lines are filtered out exactly like the
 * verified InstrumentOutput adapter so they never pollute the connection log.
 */
class OutputSessionController(
    private val transportFactory: OutputTransportFactory,
    private val encoderFactory: EncoderFactory,
    private val clock: Clock,
    private val executor: Executor,
) : OutputSessionFactory {
    override fun start(
        token: Long,
        route: InstrumentRoute,
        profile: StreamProfile,
        source: FrameSource,
        onEvent: (OutputEvent) -> Unit,
    ): OutputHandle {
        var failed: String? = null
        val listener = object : OutputListener {
            override fun log(message: String) {
                if (STATS_PREFIXES.any { message.startsWith(it) }) return
                if (message.contains("失败")) failed = message
                onEvent(OutputEvent.Log(token, message))
            }

            override fun stats(message: String) {
                onEvent(OutputEvent.Status(token, message))
            }

            override fun geometry(width: Int, height: Int) {
                onEvent(OutputEvent.Geometry(token, width, height))
            }

            override fun acknowledged(elapsedMs: Long) {
                onEvent(OutputEvent.Acknowledged(token, elapsedMs))
            }

            override fun transportLost(reason: String) {
                onEvent(OutputEvent.TransportLost(token, reason))
            }

            override fun finished(reason: String?) {
                onEvent(OutputEvent.Finished(token, reason ?: failed ?: "仪表投屏会话已结束"))
            }

            override fun report(report: StreamStatsReport) {
                onEvent(OutputEvent.Stats(token, report))
            }
        }
        val transport: OutputTransport = transportFactory.create(
            route,
            profile,
            object : OutputTransportListener {
                override fun log(message: String) = listener.log(message)
                override fun stats(message: String) = listener.stats(message)
            },
        )
        val runner = OutputSessionRunner(transport, encoderFactory, source, profile, listener, clock)
        executor.execute(runner)
        return OutputHandle { runner.stop() }
    }

    private companion object {
        val STATS_PREFIXES = listOf("FPS：", "手机耗时", "新来源帧", "封包/发送", "节奏：")
    }
}
