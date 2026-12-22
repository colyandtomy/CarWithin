package com.example.carwithin.core.protocol.port

import com.example.carwithin.core.model.host.HostSpec
import com.example.carwithin.vendor.carlife.CarLifeLink

/** Narrow wrapper around [CarLifeLink] so orchestration can be tested with a fake protocol. */
interface CarLifeProtocol {
    val canvasWidth: Int
    val canvasHeight: Int
    val isClosed: Boolean
    val isVideoStarted: Boolean
    val isEncryptionOn: Boolean
    fun configure(host: HostSpec?)
    fun connect(deadlineMs: Long)
    fun requestKeyframe(): Boolean
    fun touch(action: Int, x: Int, y: Int): Boolean
    fun stop()
}

fun interface CarLifeProtocolFactory {
    fun create(width: Int, height: Int, fps: Int, callback: CarLifeLink.Callback): CarLifeProtocol
}

/** CarLifeLink keeps its verified byte logic; this adapter only applies host dialect fields. */
class CarLifeProtocolAdapter(
    private val link: CarLifeLink,
    private val requestedWidth: Int,
    private val requestedHeight: Int,
) : CarLifeProtocol {
    override val canvasWidth: Int get() = link.canvasWidth
    override val canvasHeight: Int get() = link.canvasHeight
    override val isClosed: Boolean get() = link.isClosed
    override val isVideoStarted: Boolean get() = link.isVideoStarted
    override val isEncryptionOn: Boolean get() = link.isEncryptionOn

    override fun configure(host: HostSpec?) {
        if (host?.keepExactCanvas == true && (requestedWidth to requestedHeight) != (848 to 480)) {
            link.preferExactCanvas()
        }
        if (host != null) {
            link.configureHost(host.protocolMinor, host.defersChannels, host.officialDeviceInfo)
        }
    }

    override fun connect(deadlineMs: Long) = link.connect(deadlineMs)
    override fun requestKeyframe(): Boolean = link.requestKeyframe()
    override fun touch(action: Int, x: Int, y: Int): Boolean = link.touch(action, x, y)
    override fun stop() = link.stop()
}

/** Default factory: the verified CarLifeLink implementation. */
class CarLifeLinkFactory : CarLifeProtocolFactory {
    override fun create(width: Int, height: Int, fps: Int, callback: CarLifeLink.Callback): CarLifeProtocol =
        CarLifeProtocolAdapter(CarLifeLink(callback, width, height, fps), width, height)
}
