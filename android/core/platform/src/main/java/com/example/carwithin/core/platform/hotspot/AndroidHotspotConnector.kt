package com.example.carwithin.core.platform.hotspot

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.SupplicantState
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.example.carwithin.core.model.connection.HotspotCredentials
import com.example.carwithin.core.model.connection.WifiHotspot
import com.example.carwithin.core.session.port.HotspotConnector

/**
 * Station-mode Wi-Fi scanner/connector. Android 10+ uses [WifiNetworkSpecifier] with a process
 * binding; older releases fall back to the legacy [WifiConfiguration] flow.
 */
@SuppressLint("MissingPermission")
class AndroidHotspotConnector(private val context: Context) : HotspotConnector {
    private var listener: HotspotConnector.Listener? = null
    private val handler = Handler(Looper.getMainLooper())
    private var scanGeneration = 0
    private var legacyGeneration = 0
    private var activeCallback: ConnectivityManager.NetworkCallback? = null
    private var ownedNetwork: Network? = null
    private var ownedNetworkId: Int? = null

    override fun setListener(listener: HotspotConnector.Listener) {
        this.listener = listener
    }

    override fun scan() {
        val wifi = context.getSystemService(WifiManager::class.java)
        if (wifi == null) {
            listener?.scanFailed("此设备不支持 Wi-Fi 扫描")
            return
        }
        if (!hasPermissions()) {
            listener?.scanFailed("请先授予附近 Wi-Fi 与精确定位权限")
            return
        }
        if (!wifi.isWifiEnabled) {
            listener?.scanFailed("请先开启 Wi-Fi 后扫描热点")
            return
        }
        if (!locationEnabled()) {
            listener?.scanFailed("请开启系统定位开关后扫描热点")
            return
        }
        val generation = ++scanGeneration
        val started = runCatching { wifi.startScan() }.getOrElse { error ->
            listener?.scanFailed("扫描热点失败：${error.message ?: "系统限制"}")
            return
        }
        listener?.log(if (started) "正在扫描附近 Wi-Fi 热点…" else "系统限制了主动扫描，读取最近一次结果")
        handler.postDelayed({
            if (generation != scanGeneration) return@postDelayed
            publishScanResults(wifi)
        }, if (started) SCAN_SETTLE_MS else CACHED_SCAN_MS)
    }

    override fun connect(credentials: HotspotCredentials) {
        val wifi = context.getSystemService(WifiManager::class.java)
        if (wifi == null) {
            listener?.connectionFailed(credentials.ssid, "此设备不支持 Wi-Fi 连接")
            return
        }
        if (!hasPermissions()) {
            listener?.connectionFailed(credentials.ssid, "请先授予附近 Wi-Fi 与精确定位权限")
            return
        }
        if (!locationEnabled()) {
            listener?.connectionFailed(credentials.ssid, "请开启系统定位开关后连接热点")
            return
        }
        cancelActiveNetwork()
        listener?.connecting(credentials.ssid)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            connectWithSpecifier(credentials)
        } else {
            connectLegacy(wifi, credentials)
        }
    }

    override fun disconnect() {
        scanGeneration++
        legacyGeneration++
        handler.removeCallbacksAndMessages(null)
        cancelActiveNetwork()
        val networkId = ownedNetworkId
        ownedNetworkId = null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && networkId != null) {
            val wifi = context.getSystemService(WifiManager::class.java)
            @Suppress("DEPRECATION")
            runCatching { wifi?.disableNetwork(networkId) }
        }
    }

    override fun close() {
        disconnect()
        listener = null
    }

    private fun cancelActiveNetwork() {
        val callback = activeCallback
        activeCallback = null
        if (callback != null) {
            runCatching {
                context.getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(callback)
            }
        }
        val network = ownedNetwork
        ownedNetwork = null
        if (network != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { context.getSystemService(ConnectivityManager::class.java)?.bindProcessToNetwork(null) }
        }
    }

    private fun hasPermissions(): Boolean {
        val fineLocation = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!fineLocation) return false
        if (Build.VERSION.SDK_INT >= 33) {
            return context.checkSelfPermission(Manifest.permission.NEARBY_WIFI_DEVICES) ==
                PackageManager.PERMISSION_GRANTED
        }
        return true
    }

    private fun locationEnabled(): Boolean = if (Build.VERSION.SDK_INT >= 28) {
        context.getSystemService(LocationManager::class.java)?.isLocationEnabled == true
    } else {
        true
    }

    private fun publishScanResults(wifi: WifiManager) {
        val results = runCatching { wifi.scanResults }.getOrElse {
            listener?.scanFailed("读取热点列表失败，请检查附近 Wi-Fi 与定位权限")
            return
        }
        val strongest = LinkedHashMap<String, WifiHotspot>()
        results.forEach { result ->
            val ssid = result.SSID?.trim()?.removeSurrounding("\"")
            if (ssid.isNullOrBlank()) return@forEach
            val capabilities = result.capabilities.orEmpty()
            val secured = capabilities.contains("WPA", ignoreCase = true) ||
                capabilities.contains("WEP", ignoreCase = true) ||
                capabilities.contains("SAE", ignoreCase = true) ||
                capabilities.contains("PSK", ignoreCase = true)
            val candidate = WifiHotspot(ssid, result.BSSID, result.level, secured)
            val existing = strongest[ssid]
            if (existing == null || candidate.rssi > existing.rssi) strongest[ssid] = candidate
        }
        val sorted = strongest.values.sortedByDescending { it.rssi }
        listener?.hotspots(sorted)
    }

    private fun connectWithSpecifier(credentials: HotspotCredentials) {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        if (connectivity == null) {
            listener?.connectionFailed(credentials.ssid, "系统网络服务不可用")
            return
        }
        val specifierBuilder = WifiNetworkSpecifier.Builder().setSsid(credentials.ssid)
        if (credentials.password.isNotEmpty()) {
            runCatching { specifierBuilder.setWpa2Passphrase(credentials.password) }.onFailure {
                listener?.connectionFailed(credentials.ssid, "热点密码格式无效")
                return
            }
        }
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .setNetworkSpecifier(specifierBuilder.build())
            .build()
        val callback = object : ConnectivityManager.NetworkCallback() {
            private var finished = false

            override fun onAvailable(network: Network) {
                if (finished || activeCallback !== this) return
                finished = true
                ownedNetwork = network
                runCatching { connectivity.bindProcessToNetwork(network) }
                listener?.log("已加入 Wi-Fi 热点 ${credentials.ssid}")
                listener?.connected(credentials.ssid)
            }

            override fun onUnavailable() {
                if (finished || activeCallback !== this) return
                finished = true
                activeCallback = null
                ownedNetwork = null
                listener?.connectionFailed(
                    credentials.ssid,
                    "无法连接热点 ${credentials.ssid}，请确认热点已开启且密码正确",
                )
            }

            override fun onLost(network: Network) {
                if (ownedNetwork != network) return
                ownedNetwork = null
                runCatching { connectivity.bindProcessToNetwork(null) }
                activeCallback = null
                listener?.disconnected(credentials.ssid, "系统已释放该热点网络")
            }
        }
        activeCallback = callback
        runCatching { connectivity.requestNetwork(request, callback, CONNECT_TIMEOUT_MS) }.onFailure { error ->
            activeCallback = null
            listener?.connectionFailed(
                credentials.ssid,
                "请求连接热点失败：${error.message ?: "未知错误"}",
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun connectLegacy(wifi: WifiManager, credentials: HotspotCredentials) {
        val config = WifiConfiguration().apply {
            SSID = "\"${credentials.ssid}\""
            if (credentials.password.isNotEmpty()) {
                preSharedKey = "\"${credentials.password}\""
                allowedKeyManagement.set(WifiConfiguration.KeyMgmt.WPA_PSK)
            } else {
                allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE)
            }
        }
        val existing = runCatching {
            wifi.configuredNetworks?.firstOrNull { it.SSID == config.SSID || it.SSID == credentials.ssid }
        }.getOrNull()
        if (existing != null) runCatching { wifi.removeNetwork(existing.networkId) }
        val networkId = runCatching { wifi.addNetwork(config) }.getOrDefault(-1)
        if (networkId == -1) {
            listener?.connectionFailed(credentials.ssid, "无法保存热点配置，请确认热点已开启且密码正确")
            return
        }
        ownedNetworkId = networkId
        val generation = ++legacyGeneration
        runCatching {
            wifi.disconnect()
            wifi.enableNetwork(networkId, true)
            wifi.reconnect()
        }.onFailure { error ->
            ownedNetworkId = null
            listener?.connectionFailed(credentials.ssid, "连接热点失败：${error.message ?: "系统限制"}")
            return
        }
        waitForLegacyConnection(wifi, credentials.ssid, networkId, generation, 0)
    }

    @Suppress("DEPRECATION")
    private fun waitForLegacyConnection(
        wifi: WifiManager,
        ssid: String,
        networkId: Int,
        generation: Int,
        attempt: Int,
    ) {
        if (generation != legacyGeneration) return
        val info = runCatching { wifi.connectionInfo }.getOrNull()
        val connectedSsid = info?.ssid?.removeSurrounding("\"")
        if (connectedSsid == ssid && info?.networkId == networkId &&
            info?.supplicantState == SupplicantState.COMPLETED
        ) {
            listener?.log("已加入 Wi-Fi 热点 $ssid")
            listener?.connected(ssid)
            return
        }
        if (attempt >= LEGACY_CONNECT_ATTEMPTS) {
            listener?.connectionFailed(ssid, "连接热点超时，请确认热点已开启且密码正确")
            return
        }
        handler.postDelayed(
            { waitForLegacyConnection(wifi, ssid, networkId, generation, attempt + 1) },
            LEGACY_POLL_MS,
        )
    }

    private companion object {
        const val SCAN_SETTLE_MS = 1800L
        const val CACHED_SCAN_MS = 300L
        const val CONNECT_TIMEOUT_MS = 25_000
        const val LEGACY_POLL_MS = 500L
        const val LEGACY_CONNECT_ATTEMPTS = 40
    }
}
