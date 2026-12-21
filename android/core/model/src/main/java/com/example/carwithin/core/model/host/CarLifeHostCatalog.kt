package com.example.carwithin.core.model.host

object CarLifeHostCatalog {
    val OPPO = HostSpec(CarLifeHostId.OPPO, "OPPO Car+", "com.oplus.ocar", keepExactCanvas = true)
    val XIAOMI = HostSpec(
        CarLifeHostId.XIAOMI, "小米 CarWith", "com.miui.carlink",
        protocolMinor = 1, defersChannels = true, officialDeviceInfo = true,
    )
    val VIVO_JOVI = HostSpec(CarLifeHostId.VIVO_JOVI, "vivo Jovi InCar", "com.vivo.carlauncher")
    val BAIDU_CARLIFE = HostSpec(CarLifeHostId.BAIDU_CARLIFE, "百度 CarLife+", "com.baidu.carlife", keepExactCanvas = true)
    val HONOR = HostSpec(CarLifeHostId.HONOR, "荣耀车联（实验）", "com.hihonor.auto")

    val entries: List<HostSpec> = listOf(OPPO, XIAOMI, VIVO_JOVI, BAIDU_CARLIFE, HONOR)

    private const val HONOR_CARLIFE_ADAPTER = "com.baidu.carlife.honor"

    fun byName(name: String?): HostSpec? = entries.firstOrNull { it.id.name == name }

    fun installed(hasPackage: (String) -> Boolean): List<HostSpec> = entries.filter {
        hasPackage(it.packageName) && (it.id != CarLifeHostId.VIVO_JOVI || hasPackage("com.baidu.carlife.vivo"))
    }

    fun honorAdapterNeedsSeparateHost(hasPackage: (String) -> Boolean): Boolean =
        hasPackage(HONOR_CARLIFE_ADAPTER) && resolve(null, installed(hasPackage)) == null

    fun resolve(preferred: HostSpec?, available: List<HostSpec>): HostSpec? =
        preferred?.takeIf { it in available } ?: available.firstOrNull { it.id != CarLifeHostId.HONOR }
}
