package com.example.carwithin.core.model.host

enum class CarLifeHostId { OPPO, XIAOMI, VIVO_JOVI, BAIDU_CARLIFE, HONOR }

/**
 * Protocol dialect of a local CarLife host. Launching (Intent chains) lives in the
 * platform HostLauncher so adding a host never requires touching the model or engine.
 */
data class HostSpec(
    val id: CarLifeHostId,
    val title: String,
    val packageName: String,
    val protocolMinor: Int = 0,
    val defersChannels: Boolean = false,
    val officialDeviceInfo: Boolean = false,
    val keepExactCanvas: Boolean = false,
)
