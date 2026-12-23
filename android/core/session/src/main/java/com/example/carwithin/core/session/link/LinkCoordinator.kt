package com.example.carwithin.core.session.link

import com.example.carwithin.core.model.connection.PeerDevice
import com.example.carwithin.core.model.connection.PeerTarget
import com.example.carwithin.core.model.instrument.InstrumentSpec
import com.example.carwithin.core.protocol.route.HotspotInfo
import com.example.carwithin.core.protocol.route.InstrumentRoute
import com.example.carwithin.core.session.port.HotspotDetector
import com.example.carwithin.core.session.port.PeerTransport
import com.example.carwithin.core.session.port.ProjectionSettings

/**
 * Coordinates Wi-Fi Direct scanning/connecting and instrument hotspot confirmation.
 * All state mutations are posted to the engine actor; the coordinator never touches
 * Android Wi-Fi types directly, only [PeerTransport]/[HotspotDetector] ports.
 */
class LinkCoordinator(
    private val spec: InstrumentSpec,
    private val settings: ProjectionSettings,
    private val hotspotDetector: HotspotDetector,
    private val transport: PeerTransport,
    private val post: (() -> Unit) -> Unit,
    private val autoOutput: () -> Boolean,
    private val showAll: () -> Boolean,
    private val listener: Listener,
) {
    interface Listener {
        fun log(message: String)
        fun stateChanged()
        fun p2pRouteChanged(previous: InstrumentRoute?, next: InstrumentRoute?)
        fun connectionError(message: String)
        fun hotspotConnected()
        fun stopOutput()
    }

    var route: InstrumentRoute? = null
        private set
    var apRoute: Boolean = false
        private set
    var selectedAp: HotspotInfo? = null
        private set
    var connecting: Boolean = false
        private set

    private var inspection = 0
    private var peers: List<PeerDevice> = emptyList()
    private var existingPeer: PeerTarget? = null
    private var hotspot: HotspotInfo? = null
    private var connectionText = "仪表未连接"
    private var connectingTarget: PeerTarget? = null
    private var connectingAutomatic = false
    private var scanning = false

    init {
        transport.setListener(object : PeerTransport.Listener {
            override fun log(message: String) = post { listener.log(message) }
            override fun peers(peers: List<PeerDevice>) = post {
                this@LinkCoordinator.peers = peers
                listener.stateChanged()
            }

            override fun route(next: InstrumentRoute?) = post { handleRoute(next) }
            override fun failure(message: String) = post {
                if (!apRoute) listener.connectionError(message)
            }
            override fun connectionStatus(message: String, connecting: Boolean) = post {
                if (apRoute) return@post
                connectionText = message
                this@LinkCoordinator.connecting = connecting
                if (!connecting) {
                    connectingTarget = null
                    connectingAutomatic = false
                }
                listener.stateChanged()
            }
            override fun scanning(active: Boolean) = post {
                if (scanning == active) return@post
                scanning = active
                listener.stateChanged()
            }
        })
    }

    fun snapshot(showAll: Boolean): LinkState {
        val current = route
        return when {
            current != null -> LinkState.Connected(
                current,
                if (apRoute) LinkKind.HOTSPOT else LinkKind.P2P,
                connectionText,
            )
            connecting -> LinkState.Connecting(connectionText, connectingTarget, connectingAutomatic)
            else -> LinkState.Disconnected(
                connectionText,
                peers,
                showAll,
                existingPeer,
                hotspot,
                scanning = scanning,
            )
        }
    }

    fun scan() {
        if (!spec.supportsPeer || route != null || connecting) return
        transport.scan()
        inspectConnections()
    }

    fun connect(device: PeerDevice) {
        if (route != null || connecting || !spec.matchesP2p(device.name, showAll())) return
        stopScanFeedback()
        runCatching { PeerTarget(device.name, device.address) }
            .onSuccess { transport.connect(it, false) }
            .onFailure { listener.log("设备缺少完整名称或地址") }
    }

    fun reusePeer(peer: PeerTarget) {
        if (route != null || connecting || existingPeer != peer ||
            !spec.matchesP2p(peer.name(), showAll())
        ) return
        stopScanFeedback()
        transport.connect(peer, false, true)
    }

    fun connectSavedTarget(target: PeerTarget) {
        if (!spec.supportsPeer || route != null || connecting) return
        if (!spec.matchesP2p(target.name(), showAll())) return
        stopScanFeedback()
        transport.connect(target, false)
    }

    fun automaticConnect(target: PeerTarget) {
        if (!spec.supportsPeer || connecting) return
        stopScanFeedback()
        transport.connect(target, true, false)
    }

    private fun stopScanFeedback() {
        if (!scanning) return
        scanning = false
        listener.stateChanged()
    }

    fun disconnect() {
        inspection++
        selectedAp = null
        existingPeer = null
        hotspot = null
        peers = emptyList()
        scanning = false
        if (!apRoute) {
            // Clear the P2P route immediately: the transport disconnect callback is async and a
            // subsequent hotspot join must not be blocked by a stale route.
            if (route != null) listener.stopOutput()
            route = null
            transport.disconnect()
            connecting = false
            connectingTarget = null
            connectingAutomatic = false
            connectionText = "仪表未连接"
            listener.stateChanged()
            return
        }
        listener.stopOutput()
        apRoute = false
        route = null
        connectionText = "仪表未连接"
        listener.stateChanged()
    }

    fun instrumentGateway(): String = settings.gateway(spec) ?: spec.apGateway ?: ""

    fun inspectConnections(tryRememberedAp: Boolean = false, onChecked: (() -> Unit)? = null) {
        if (!spec.supportsPeer || route != null || connecting) return
        val id = ++inspection
        val rememberedSsid = settings.rememberedHotspot(spec)?.substringBefore("/")
            ?.takeIf { it.isNotBlank() }
        val ap = hotspotDetector.current(spec, rememberedSsid)
        existingPeer = null
        hotspot = ap
        listener.stateChanged()
        transport.inspect { peer ->
            post { handleInspectResult(id, ap, peer, tryRememberedAp, onChecked) }
        }
    }

    fun connectInstrumentAp(expected: HotspotInfo?, gatewayOverride: String? = null) {
        if (!spec.supportsAp || route != null || connecting) return
        val ap = hotspotDetector.current(spec, expected?.ssid)
        val address = gatewayOverride ?: instrumentGateway()
        val problem = when {
            ap == null -> "未检测到可用的仪表热点，请检查系统 Wi-Fi 和网关"
            ap != expected -> "当前网络已改变，请重新核对热点"
            spec.usesNamedAp && ap.ssid == null -> "无法读取热点名，请检查精确位置权限和系统定位开关"
            spec.usesNamedAp && !spec.matches(ap.ssid) -> "热点名称与所选仪表不符，请核对网络"
            !spec.acceptsHotspot(ap.ssid, ap.gateway, address) -> "网关不匹配，请核对当前 Wi-Fi 和仪表地址"
            else -> null
        }
        if (ap == null || problem != null) {
            connectionText = problem.orEmpty()
            hotspot = ap
            listener.stateChanged()
            return
        }
        inspection++
        apRoute = true
        selectedAp = ap
        transport.disconnect()
        if (spec.usesManualGateway) settings.setGateway(spec, address)
        // A newly established hotspot replaces any previously saved P2P connection.
        settings.forgetTarget(spec)
        ap.identity?.let { settings.rememberHotspot(spec, it) }
        route = ap.route
        existingPeer = null
        hotspot = null
        connecting = false
        connectingTarget = null
        connectingAutomatic = false
        connectionText = "已选择仪表热点 · ${ap.label}"
        listener.stateChanged()
        listener.hotspotConnected()
    }

    fun setConnectionMessage(message: String) {
        connectionText = message
        listener.stateChanged()
    }

    fun invalidateInspection() {
        inspection++
    }

    fun close() {
        transport.close()
    }

    private fun handleRoute(next: InstrumentRoute?) {
        if (apRoute) return
        val previous = route
        if (next != previous) listener.stopOutput()
        route = next
        existingPeer = null
        hotspot = null
        connecting = false
        connectingTarget = null
        connectingAutomatic = false
        scanning = false
        if (next != null) {
            connectionText = "P2P 已连接 · ${next.target.name()}"
            // A newly established P2P connection replaces any previously saved hotspot.
            settings.rememberTarget(spec, next.target)
            settings.forgetHotspot(spec)
        }
        listener.p2pRouteChanged(previous, next)
    }

    private fun handleInspectResult(
        id: Int,
        ap: HotspotInfo?,
        peer: PeerTarget?,
        tryRememberedAp: Boolean,
        onChecked: (() -> Unit)?,
    ) {
        if (id != inspection || route != null || connecting) return
        existingPeer = peer
        listener.stateChanged()
        val remembered = settings.rememberedHotspot(spec)
        if (tryRememberedAp && autoOutput() && peer == null && ap != null &&
            remembered != null && remembered == ap.identity
        ) {
            connectInstrumentAp(ap, instrumentGateway())
        } else {
            onChecked?.invoke()
        }
    }

}
