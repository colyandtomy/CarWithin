package com.example.carwithin.core.protocol.port

import com.example.carwithin.core.model.profile.MediaSize
import com.example.carwithin.core.model.profile.StreamProfile
import com.example.carwithin.core.protocol.route.InstrumentRoute

/** One output session transport (EasyConn/PXC for KYMCO H150). */
interface OutputTransport : AutoCloseable {
    /** Performs the full handshake and returns the media size negotiated by the instrument. */
    fun connect(): MediaSize
    fun sendFrame(annexB: ByteArray)
    fun cancelFrameRead()
}

interface OutputTransportListener {
    fun log(message: String)
    fun stats(message: String)
}

fun interface OutputTransportFactory {
    fun create(route: InstrumentRoute, profile: StreamProfile, listener: OutputTransportListener): OutputTransport
}
