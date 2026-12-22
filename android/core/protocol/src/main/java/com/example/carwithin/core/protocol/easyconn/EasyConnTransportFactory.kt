package com.example.carwithin.core.protocol.easyconn

import com.example.carwithin.core.model.profile.StreamProfile
import com.example.carwithin.core.protocol.port.OutputTransport
import com.example.carwithin.core.protocol.port.OutputTransportFactory
import com.example.carwithin.core.protocol.port.OutputTransportListener
import com.example.carwithin.core.protocol.route.InstrumentRoute

/** Wires the protocol module's EasyConn transport into the session output pipeline. */
class EasyConnTransportFactory(
    private val identityStore: InstrumentIdentityStore,
    private val descriptor: DeviceDescriptor,
) : OutputTransportFactory {
    override fun create(
        route: InstrumentRoute,
        profile: StreamProfile,
        listener: OutputTransportListener,
    ): OutputTransport = EasyConnConnection(route, profile, listener, identityStore, descriptor)
}
