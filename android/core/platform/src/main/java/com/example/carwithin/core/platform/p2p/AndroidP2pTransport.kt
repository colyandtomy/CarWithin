package com.example.carwithin.core.platform.p2p

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkInfo
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pGroup
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.example.carwithin.core.model.connection.PeerDevice
import com.example.carwithin.core.model.connection.PeerTarget
import com.example.carwithin.core.platform.system.AndroidClock
import com.example.carwithin.core.protocol.route.InstrumentRoute
import com.example.carwithin.core.session.port.Clock
import com.example.carwithin.core.session.port.PeerTransport
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections

/**
 * Wi-Fi Direct transport migrated from the verified P2pController. All manager callbacks and
 * state live on the main thread; a route is never exposed before owner validation.
 */
@SuppressLint("MissingPermission")
class AndroidP2pTransport(
    private val context: Context,
    private val clock: Clock = AndroidClock(),
) : PeerTransport {
    private var listener: PeerTransport.Listener? = null
    private val main = Handler(Looper.getMainLooper())
    private val manager = context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private var channel: WifiP2pManager.Channel? = null
    private var target: PeerTarget? = null
    private var route: InstrumentRoute? = null
    private var generation = 0
    private var verification = 0
    private var closed = false
    private var connecting = false
    private var awaitingGroup = false
    private var requestedConnection = false
    private var scanning = false
    private var cleanupTarget: PeerTarget? = null
    private var cleanupToken = 0
    private var pendingScan = false
    private var recentCancelTarget: PeerTarget? = null
    private var recentCancelToken = 0
    private var scanFeedbackActive = false
    private var scanFeedbackToken = 0

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val enabled = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1) ==
                        WifiP2pManager.WIFI_P2P_STATE_ENABLED
                    listener?.log(if (enabled) "P2P 可用" else "P2P 未启用，请检查 Wi-Fi 和系统定位开关")
                    if (!enabled) fail("请开启 Wi-Fi 后重试", cleanGroup = false)
                }
                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> refreshPeers()
                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    @Suppress("DEPRECATION")
                    val info = intent.getParcelableExtra<NetworkInfo>(WifiP2pManager.EXTRA_NETWORK_INFO)
                    if (info != null && !info.isConnected) {
                        if (route != null) fail("P2P 链路已断开")
                    } else if (route == null && !connecting && cleanupTarget != null) {
                        // The cancelled connection may have completed racing with cancelConnect.
                        scheduleCleanupCheck(cleanupToken, cleanupTarget!!, 0, CLEANUP_POLL_MS)
                    } else if (route == null && !connecting && recentCancelTarget != null) {
                        removeOrphanGroupIfNeeded(recentCancelTarget!!)
                    } else {
                        verify(generation)
                    }
                }
            }
        }
    }

    init {
        if (manager != null) {
            channel = manager.initialize(context, Looper.getMainLooper(), WifiP2pManager.ChannelListener {
                channel = null
                fail("P2P 系统通道已关闭，请重新打开 App", cleanGroup = false)
            })
        }
        val filter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(receiver, filter)
        }
    }

    override fun setListener(listener: PeerTransport.Listener) {
        this.listener = listener
    }

    private fun ready(): Boolean {
        if (closed || manager == null || channel == null) {
            listener?.log("此设备的 P2P 服务不可用")
            return false
        }
        val permission = if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
        if (context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            listener?.log("请先授予附近 Wi-Fi / 定位权限")
            return false
        }
        return true
    }

    override fun scan() {
        if (connecting || route != null || !ready()) return
        if (cleanupTarget != null) {
            // Wait for the cancelled attempt's P2P group to be removed; discovering while a
            // stale group is still formed hides the instrument from the peer list.
            pendingScan = true
            listener?.connectionStatus("正在断开上一次连接，稍候扫描…", false)
            beginScanFeedback()
            return
        }
        startDiscovery()
    }

    private fun startDiscovery() {
        if (connecting || route != null || !ready()) return
        scanning = true
        val gen = ++generation
        if (route == null) listener?.connectionStatus("正在扫描 P2P 设备…", false)
        beginScanFeedback()
        resetPeerCacheThenDiscover(gen)
    }

    /**
     * Keeps the scan-progress indicator visible for a bounded time while discovery runs, so
     * pressing "扫描热点" gives immediate feedback even when no device answers right away.
     * Cleared early when a connection starts or the scan fails.
     */
    private fun beginScanFeedback() {
        scanFeedbackToken++
        val token = scanFeedbackToken
        if (!scanFeedbackActive) {
            scanFeedbackActive = true
            listener?.scanning(true)
        }
        main.postDelayed({
            if (token == scanFeedbackToken) endScanFeedback()
        }, SCAN_FEEDBACK_MS)
    }

    private fun endScanFeedback() {
        scanFeedbackToken++
        if (!scanFeedbackActive) return
        scanFeedbackActive = false
        listener?.scanning(false)
    }

    /**
     * A failed or cancelled connect makes the system P2P service remove that peer from its
     * device list (for example in InactiveState after a group negotiation failure), while
     * wpa_supplicant keeps the peer cached as "already reported" and never emits
     * P2P-DEVICE-FOUND for it again. The device then stays invisible to every later scan
     * until the phone reboots (which restarts supplicant).
     *
     * Issuing STOP_DISCOVERY while the service is idle makes the framework call
     * p2pFlush(), clearing supplicant's cached peer entries, so the following discovery
     * reports every nearby device again - including the one that just failed.
     */
    private fun resetPeerCacheThenDiscover(gen: Int) {
        val m = manager ?: return
        val proceed = {
            if (current(gen) && scanning) requestDiscovery(gen, 0)
        }
        m.stopPeerDiscovery(channel, object : WifiP2pManager.ActionListener {
            override fun onSuccess() = proceed()

            override fun onFailure(reason: Int) = proceed()
        })
    }

    private fun requestDiscovery(gen: Int, attempt: Int) {
        if (!current(gen) || !scanning) return
        val m = manager ?: return
        if (attempt > 0) {
            // A failed connection can leave the system P2P stack briefly busy/stuck in a
            // negotiation state. Clear stale requests before retrying discovery so the
            // previously failed device can be discovered again.
            runCatching { m.stopPeerDiscovery(channel, null) }
            runCatching { m.cancelConnect(channel, null) }
        }
        m.discoverPeers(channel, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                if (!current(gen)) return
                refreshPeers()
                schedulePeerPolling(gen, 0)
            }

            override fun onFailure(reason: Int) {
                if (!current(gen)) return
                if (attempt < DISCOVERY_RETRY_ATTEMPTS &&
                    (reason == WifiP2pManager.BUSY || reason == WifiP2pManager.ERROR)
                ) {
                    listener?.log("重新发起 P2P 扫描（第 ${attempt + 2} 次）")
                    main.postDelayed({
                        if (current(gen)) requestDiscovery(gen, attempt + 1)
                    }, DISCOVERY_RETRY_MS)
                    return
                }
                scanning = false
                endScanFeedback()
                val message = "P2P 扫描失败（$reason），请检查 Wi-Fi 和定位开关"
                listener?.log(message)
                if (!connecting && route == null) {
                    listener?.connectionStatus(message, false)
                    listener?.failure(message)
                }
            }
        })
    }

    /**
     * Periodic peer-list refresh while discovery is active. Some devices drop the final
     * PEERS_CHANGED broadcast after a failed/aborted connection; polling guarantees the
     * previously failed peer (and other nearby devices) still reach the UI.
     */
    private fun schedulePeerPolling(gen: Int, attempt: Int) {
        if (attempt >= PEER_POLL_ATTEMPTS) return
        main.postDelayed({
            if (current(gen) && scanning && !connecting && route == null) {
                refreshPeers()
                schedulePeerPolling(gen, attempt + 1)
            }
        }, PEER_POLL_MS)
    }

    private fun refreshPeers() {
        val gen = generation
        if (!scanning || !ready()) return
        manager?.requestPeers(channel, WifiP2pManager.PeerListListener { list ->
            if (!current(gen) || !scanning) return@PeerListListener
            val devices = list?.deviceList?.toList().orEmpty()
            listener?.peers(devices.map { device ->
                PeerDevice(device.deviceName.orEmpty(), device.deviceAddress.orEmpty(), device.status)
            })
            if (!connecting && route == null) {
                listener?.connectionStatus(
                    if (devices.isEmpty()) "正在查找 P2P 设备，请确认仪表可被发现"
                    else "请核对设备名称和地址",
                    false,
                )
            }
        })
    }

    override fun inspect(onResult: (PeerTarget?) -> Unit) {
        if (!ready() || cleanupTarget != null) {
            onResult(null)
            return
        }
        val gen = generation
        manager?.requestGroupInfo(channel, WifiP2pManager.GroupInfoListener { group ->
            if (!current(gen)) return@GroupInfoListener
            val owner = if (group != null && !group.isGroupOwner) group.owner else null
            var candidate: PeerTarget? = null
            if (owner?.deviceAddress != null) {
                var name: String? = owner.deviceName
                if (name == null || name.trim().isEmpty()) name = group?.networkName
                if (name != null) {
                    candidate = runCatching { PeerTarget(name, owner.deviceAddress) }.getOrNull()
                }
            }
            onResult(candidate)
        })
    }

    override fun connect(target: PeerTarget, automatic: Boolean, existingOnly: Boolean) {
        if (!ready() || connecting) return
        if (route?.target == target) return
        if (cleanupTarget != null) {
            listener?.failure("正在取消上一次连接，请稍候重试")
            return
        }
        endScanFeedback()
        val gen = ++generation
        scanning = false
        requestedConnection = false
        this.target = target
        invalidate()
        connecting = true
        awaitingGroup = false
        updateStatus(if (automatic) "正在尝试重连上次的仪表…" else "正在查找所选仪表…")
        lookupGroupAndConnect(gen, target, existingOnly, 0)
        main.postDelayed({
            if (!current(gen) || !connecting) return@postDelayed
            if (requestedConnection && ready()) {
                // 系统连接取消可能抛错；无论清理是否成功都必须退出连接中状态。
                runCatching { manager?.cancelConnect(channel, null) }
            }
            fail("P2P 连接超时，请检查仪表是否可连接后重试")
        }, 30_000)
    }

    private fun lookupGroupAndConnect(
        gen: Int,
        wanted: PeerTarget,
        existingOnly: Boolean,
        retries: Int,
    ) {
        manager?.requestGroupInfo(channel, WifiP2pManager.GroupInfoListener { group ->
            if (!current(gen)) return@GroupInfoListener
            when {
                group == null -> {
                    if (existingOnly) fail("原来的 P2P 连接已断开，请重新检查")
                    else findTarget(gen, clock.elapsedMs() + 10_000, true)
                }
                matchesGroup(group, wanted) -> {
                    awaitingGroup = true
                    verify(gen)
                }
                isCancelledGroup(group, cleanupTarget ?: recentCancelTarget) &&
                    retries < CLEANUP_REJOIN_RETRIES -> {
                    // A group left over from a just-cancelled attempt blocks connecting; drop it
                    // and retry instead of reporting an unrelated existing P2P connection.
                    runCatching { manager?.removeGroup(channel, null) }
                    main.postDelayed({
                        if (current(gen)) lookupGroupAndConnect(gen, wanted, existingOnly, retries + 1)
                    }, CLEANUP_POLL_MS)
                }
                else -> fail("已有其他 P2P 连接，请先在系统中断开后再连接仪表")
            }
        })
    }

    private fun findTarget(gen: Int, deadline: Long, startDiscovery: Boolean) {
        if (!current(gen)) return
        manager?.requestPeers(channel, WifiP2pManager.PeerListListener { list ->
            if (!current(gen)) return@PeerListListener
            val wanted = target ?: return@PeerListListener
            for (peer in list?.deviceList.orEmpty()) {
                if (wanted.matches(peer.deviceName, peer.deviceAddress)) {
                    startConnect(gen, peer.deviceAddress)
                    return@PeerListListener
                }
            }
            if (clock.elapsedMs() >= deadline) {
                fail("未找到所选仪表，请开启仪表投屏后重试")
                return@PeerListListener
            }
            if (startDiscovery) manager?.discoverPeers(channel, action("扫描仪表", {}, gen))
            main.postDelayed({ findTarget(gen, deadline, false) }, 800)
        })
    }

    private fun startConnect(gen: Int, address: String) {
        val config = WifiP2pConfig().apply {
            deviceAddress = address
            wps.setup = WpsInfo.PBC
            groupOwnerIntent = 0
        }
        val wanted = target ?: return
        updateStatus("正在连接 ${wanted.name()}，请留意系统提示")
        requestedConnection = true
        manager?.connect(channel, config, action("连接请求", {
            awaitingGroup = true
            verify(gen)
        }, gen))
    }

    private fun matchesGroup(group: WifiP2pGroup, wanted: PeerTarget? = target): Boolean {
        if (wanted == null) return false
        val owner = group.owner
        return !group.isGroupOwner && owner != null &&
            wanted.matchesOwner(owner.deviceName, group.networkName, owner.deviceAddress)
    }

    private fun isCancelledGroup(group: WifiP2pGroup, cancelled: PeerTarget?): Boolean {
        if (cancelled == null) return false
        if (group.isGroupOwner) return true
        val owner = group.owner ?: return true
        return cancelled.mac().equals(owner.deviceAddress, ignoreCase = true) ||
            cancelled.matchesOwner(owner.deviceName, group.networkName, owner.deviceAddress)
    }

    private fun updateStatus(message: String) {
        listener?.connectionStatus(message, connecting)
        listener?.log(message)
    }

    private fun fail(message: String, notify: Boolean = true, cleanGroup: Boolean = true) {
        val previousTarget = target
        val cancelPending = requestedConnection && connecting
        val mayHaveGroup = requestedConnection || awaitingGroup || route != null
        endScanFeedback()
        generation++
        scanning = false
        requestedConnection = false
        target = null
        connecting = false
        awaitingGroup = false
        invalidate()
        updateStatus(message)
        if (notify) listener?.failure(message)
        if (cleanGroup && mayHaveGroup && previousTarget != null && ready()) {
            // Any failed/cancelled attempt that may have formed a P2P group must drop it,
            // otherwise the instrument stays hidden from later Wi-Fi Direct scans.
            startCleanup(previousTarget, cancelPending)
        }
    }

    private fun current(gen: Int): Boolean = !closed && generation == gen

    private fun verify(gen: Int) {
        if (!awaitingGroup || target == null || !ready()) return
        val check = ++verification
        manager?.requestConnectionInfo(channel, WifiP2pManager.ConnectionInfoListener { info ->
            if (!current(gen) || verification != check) return@ConnectionInfoListener
            if (!info.groupFormed) {
                if (route != null) fail("P2P 链路已断开")
                else retryVerification(gen, check)
                return@ConnectionInfoListener
            }
            manager?.requestGroupInfo(channel, WifiP2pManager.GroupInfoListener { group ->
                if (!current(gen) || verification != check) return@GroupInfoListener
                if (group == null) {
                    retryVerification(gen, check)
                    return@GroupInfoListener
                }
                if (info.isGroupOwner || !matchesGroup(group)) {
                    fail("P2P 组主身份与所选仪表不符，连接未通过核对")
                    return@GroupInfoListener
                }
                try {
                    val remote = info.groupOwnerAddress as? Inet4Address
                        ?: throw IllegalStateException("未获得仪表 IPv4")
                    val iface = group.getInterface() ?: throw IllegalStateException("P2P 接口尚未就绪")
                    val ni = NetworkInterface.getByName(iface)
                        ?: throw IllegalStateException("P2P 接口尚未就绪")
                    var local: Inet4Address? = null
                    for (ip in Collections.list(ni.inetAddresses)) {
                        if (ip is Inet4Address && !ip.isLoopbackAddress) local = ip
                    }
                    val localAddress = local ?: run {
                        retryVerification(gen, check)
                        return@GroupInfoListener
                    }
                    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                    var network: Network? = null
                    for (n in cm.allNetworks) {
                        val lp = cm.getLinkProperties(n)
                        if (lp != null && iface == lp.interfaceName) network = n
                    }
                    val wanted = target ?: return@GroupInfoListener
                    val next = InstrumentRoute(wanted, iface, localAddress, remote, network)
                    connecting = false
                    if (route != null && route == next) return@GroupInfoListener
                    if (route != null) invalidate()
                    route = next
                    clearRecentCancel()
                    listener?.log(
                        "身份已核对：${wanted.mac()}，$iface ${localAddress.hostAddress} → ${remote.hostAddress}"
                    )
                    listener?.route(next)
                } catch (error: Exception) {
                    if (connecting) retryVerification(gen, check)
                    else fail("P2P 路由不可用：${error.message}")
                }
            })
        })
    }

    private fun retryVerification(gen: Int, check: Int) {
        if (connecting) {
            main.postDelayed({
                if (current(gen) && verification == check) verify(gen)
            }, 500)
        }
    }

    private fun action(name: String, success: Runnable, gen: Int): WifiP2pManager.ActionListener =
        object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                if (current(gen)) success.run()
            }

            override fun onFailure(reason: Int) {
                if (current(gen)) fail("${name}失败（$reason），请检查 Wi-Fi 和仪表状态")
            }
        }

    private fun invalidate() {
        verification++
        route = null
        listener?.route(null)
    }

    override fun disconnect() {
        fail("已断开 P2P", notify = false)
    }

    /**
     * Tears down a P2P group created by a connection attempt that was cancelled mid-flight.
     * Runs independently from discovery generations so an immediate re-scan cannot drop the
     * cleanup callback; scans requested meanwhile are replayed once the group is gone.
     */
    private fun startCleanup(target: PeerTarget, cancelPending: Boolean) {
        val token = ++cleanupToken
        cleanupTarget = target
        listener?.log("正在清理失败或取消连接残留的 P2P 状态")
        if (cancelPending) runCatching { manager?.cancelConnect(channel, null) }
        scheduleCleanupCheck(token, target, 0, 0L)
        // Platform callbacks can be dropped (for example while Wi-Fi is turning off); never
        // leave scanning/connecting blocked forever waiting for the group-info callback.
        main.postDelayed({
            if (token == cleanupToken) finishCleanup(token)
        }, CLEANUP_TIMEOUT_MS)
    }

    private fun scheduleCleanupCheck(token: Int, target: PeerTarget, attempt: Int, delayMs: Long) {
        if (delayMs <= 0L) {
            main.post { attemptCleanup(token, target, attempt) }
        } else {
            main.postDelayed({ attemptCleanup(token, target, attempt) }, delayMs)
        }
    }

    private fun attemptCleanup(token: Int, target: PeerTarget, attempt: Int) {
        if (token != cleanupToken) return
        val m = manager
        val ch = channel
        if (!ready() || m == null || ch == null) {
            finishCleanup(token)
            return
        }
        m.requestGroupInfo(ch, WifiP2pManager.GroupInfoListener { group ->
            if (token != cleanupToken) return@GroupInfoListener
            if (group == null) {
                if (attempt < CLEANUP_NULL_RECHECKS) {
                    scheduleCleanupCheck(token, target, attempt + 1, CLEANUP_POLL_MS)
                } else {
                    finishCleanup(token)
                }
                return@GroupInfoListener
            }
            // A connect attempt only starts when no group exists, so any group present while
            // cleaning up its failure/cancel belongs to that attempt even if the owner info is
            // incomplete or differs (for example after a WPS/password failure).
            if (attempt >= CLEANUP_MAX_REMOVE_ATTEMPTS) {
                finishCleanup(token)
                return@GroupInfoListener
            }
            if (attempt == 0) listener?.log("正在移除残留的 P2P 分组")
            runCatching { m.removeGroup(ch, null) }
            scheduleCleanupCheck(token, target, attempt + 1, CLEANUP_POLL_MS)
        })
    }

    private fun finishCleanup(token: Int) {
        if (token != cleanupToken) return
        cleanupToken++
        val target = cleanupTarget
        cleanupTarget = null
        if (target != null) rememberRecentCancel(target)
        if (pendingScan) {
            pendingScan = false
            startDiscovery()
        }
    }

    private fun rememberRecentCancel(target: PeerTarget) {
        recentCancelTarget = target
        val token = ++recentCancelToken
        main.postDelayed({
            if (token == recentCancelToken) recentCancelTarget = null
        }, RECENT_CANCEL_WINDOW_MS)
    }

    private fun clearRecentCancel() {
        recentCancelToken++
        recentCancelTarget = null
    }

    private fun removeOrphanGroupIfNeeded(target: PeerTarget) {
        val m = manager
        val ch = channel
        if (!ready() || m == null || ch == null) return
        m.requestGroupInfo(ch, WifiP2pManager.GroupInfoListener { group ->
            if (group == null || route != null || connecting) return@GroupInfoListener
            if (!isCancelledGroup(group, target)) return@GroupInfoListener
            runCatching { m.removeGroup(ch, null) }
            listener?.log("已清理取消连接残留的 P2P 分组")
            clearRecentCancel()
            if (scanning) {
                main.postDelayed({
                    if (scanning && route == null && !connecting && cleanupTarget == null) {
                        startDiscovery()
                    }
                }, CLEANUP_POLL_MS)
            }
        })
    }

    override fun close() {
        generation++
        cleanupToken++
        recentCancelToken++
        scanFeedbackToken++
        scanFeedbackActive = false
        cleanupTarget = null
        recentCancelTarget = null
        pendingScan = false
        closed = true
        main.removeCallbacksAndMessages(null)
        invalidate()
        runCatching { context.unregisterReceiver(receiver) }
        channel?.let { ch ->
            if (Build.VERSION.SDK_INT >= 27) ch.close()
            channel = null
        }
    }

    private companion object {
        const val CLEANUP_POLL_MS = 300L
        const val CLEANUP_NULL_RECHECKS = 2
        const val CLEANUP_MAX_REMOVE_ATTEMPTS = 8
        const val CLEANUP_REJOIN_RETRIES = 4
        const val CLEANUP_TIMEOUT_MS = 4_000L
        const val RECENT_CANCEL_WINDOW_MS = 10_000L
        const val DISCOVERY_RETRY_ATTEMPTS = 4
        const val DISCOVERY_RETRY_MS = 600L
        const val PEER_POLL_MS = 1_000L
        const val PEER_POLL_ATTEMPTS = 6
        const val SCAN_FEEDBACK_MS = 6_000L
    }
}
