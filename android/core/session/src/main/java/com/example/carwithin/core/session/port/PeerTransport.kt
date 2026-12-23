package com.example.carwithin.core.session.port

import com.example.carwithin.core.model.connection.PeerDevice
import com.example.carwithin.core.model.connection.PeerTarget
import com.example.carwithin.core.protocol.route.InstrumentRoute

/** Platform-independent Wi-Fi Direct transport used by [com.example.carwithin.core.session.link.LinkCoordinator]. */
interface PeerTransport {
    interface Listener {
        fun log(message: String)
        fun peers(peers: List<PeerDevice>)
        fun route(next: InstrumentRoute?)
        fun connectionStatus(message: String, connecting: Boolean)

        /** Explicit P2P connection or scan failure that should surface as a toast. */
        fun failure(message: String) {}

        /** True while a nearby P2P scan is in progress so the UI can show scan feedback. */
        fun scanning(active: Boolean) {}
    }

    fun setListener(listener: Listener)
    fun scan()

    /** Reads an existing P2P group without discovery/join. Result is null when none or not owned by a peer. */
    fun inspect(onResult: (PeerTarget?) -> Unit)
    fun connect(target: PeerTarget, automatic: Boolean, existingOnly: Boolean = false)
    fun disconnect()
    fun close()
}
