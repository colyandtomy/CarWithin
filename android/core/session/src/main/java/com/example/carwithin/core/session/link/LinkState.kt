package com.example.carwithin.core.session.link

import com.example.carwithin.core.model.connection.PeerDevice
import com.example.carwithin.core.model.connection.PeerTarget
import com.example.carwithin.core.model.error.ProjectionError
import com.example.carwithin.core.protocol.route.HotspotInfo
import com.example.carwithin.core.protocol.route.InstrumentRoute

enum class LinkKind { P2P, HOTSPOT }

/** State of the instrument link (Wi-Fi Direct or the instrument's own hotspot). */
sealed interface LinkState {
    val message: String
    val peers: List<PeerDevice> get() = emptyList()
    val existingPeer: PeerTarget? get() = null
    val hotspot: HotspotInfo? get() = null
    val isConnected: Boolean get() = false
    val isConnecting: Boolean get() = false
    val scanning: Boolean get() = false
    val route: InstrumentRoute? get() = null
    val kind: LinkKind? get() = null

    data class Disconnected(
        override val message: String = "仪表未连接",
        override val peers: List<PeerDevice> = emptyList(),
        val showAll: Boolean = false,
        override val existingPeer: PeerTarget? = null,
        override val hotspot: HotspotInfo? = null,
        override val scanning: Boolean = false,
    ) : LinkState

    data class Connecting(
        override val message: String,
        val target: PeerTarget? = null,
        val automatic: Boolean = false,
    ) : LinkState {
        override val isConnecting: Boolean get() = true
    }

    data class Connected(
        override val route: InstrumentRoute,
        override val kind: LinkKind,
        override val message: String,
    ) : LinkState {
        override val isConnected: Boolean get() = true
    }

    data class Failed(
        override val message: String,
        val error: ProjectionError? = null,
    ) : LinkState
}
