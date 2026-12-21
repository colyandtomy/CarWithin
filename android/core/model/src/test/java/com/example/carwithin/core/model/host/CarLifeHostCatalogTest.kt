package com.example.carwithin.core.model.host

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CarLifeHostCatalogTest {
    private val catalog = CarLifeHostCatalog

    @Test
    fun automaticSelectionPreservesOppoAndExplicitSelectionCanOverrideIt() {
        val packages = setOf("com.oplus.ocar", "com.miui.carlink", "com.baidu.carlife")
        val hosts = catalog.installed(packages::contains)
        assertEquals(catalog.OPPO, catalog.resolve(null, hosts))
        assertEquals(catalog.XIAOMI, catalog.resolve(catalog.XIAOMI, hosts))
    }

    @Test
    fun missingPreferredHostFallsBackAndVivoRequiresBothPackages() {
        val packages = setOf("com.vivo.carlauncher", "com.baidu.carlife")
        val hosts = catalog.installed(packages::contains)
        assertEquals(catalog.BAIDU_CARLIFE, catalog.resolve(catalog.VIVO_JOVI, hosts))
        val withVivo = catalog.installed((packages + "com.baidu.carlife.vivo")::contains)
        assertEquals(catalog.VIVO_JOVI, catalog.resolve(null, withVivo))
        assertNull(catalog.resolve(null, emptyList()))
    }

    @Test
    fun honorAdapterIsNotUsedAsTheSamePhoneHost() {
        val onlyAdapter = setOf("com.baidu.carlife.honor")
        assertEquals(emptyList<HostSpec>(), catalog.installed(onlyAdapter::contains))
        assertEquals(true, catalog.honorAdapterNeedsSeparateHost(onlyAdapter::contains))

        val withBaidu = onlyAdapter + "com.baidu.carlife"
        assertEquals(false, catalog.honorAdapterNeedsSeparateHost(withBaidu::contains))
        assertEquals(catalog.BAIDU_CARLIFE, catalog.resolve(null, catalog.installed(withBaidu::contains)))
    }

    @Test
    fun honorCarConnectIsVisibleButRequiresExplicitSelection() {
        val honor = setOf("com.hihonor.auto", "com.baidu.carlife.honor")
        val hosts = catalog.installed(honor::contains)
        assertEquals(listOf(catalog.HONOR), hosts)
        assertNull(catalog.resolve(null, hosts))
        assertEquals(catalog.HONOR, catalog.resolve(catalog.HONOR, hosts))

        val withBaidu = catalog.installed((honor + "com.baidu.carlife")::contains)
        assertEquals(catalog.BAIDU_CARLIFE, catalog.resolve(null, withBaidu))
        assertEquals(catalog.BAIDU_CARLIFE,
            catalog.resolve(catalog.HONOR, listOf(catalog.BAIDU_CARLIFE)))
    }

    @Test
    fun protocolTraitsFollowTheVerifiedHostBehaviour() {
        assertEquals(0, catalog.OPPO.protocolMinor)
        assertEquals(false, catalog.OPPO.defersChannels)
        assertEquals(false, catalog.OPPO.officialDeviceInfo)
        assertEquals(1, catalog.XIAOMI.protocolMinor)
        assertEquals(true, catalog.XIAOMI.defersChannels)
        assertEquals(true, catalog.XIAOMI.officialDeviceInfo)
    }

    @Test
    fun exactCanvasIsDeclaredPerHostRatherThanHardcodedAtCallSite() {
        assertEquals(true, catalog.BAIDU_CARLIFE.keepExactCanvas)
        assertEquals(true, catalog.OPPO.keepExactCanvas)
        assertEquals(false, catalog.VIVO_JOVI.keepExactCanvas)
        assertEquals(false, catalog.HONOR.keepExactCanvas)
        assertEquals(false, catalog.XIAOMI.keepExactCanvas)
        assertEquals(true, catalog.XIAOMI.officialDeviceInfo)
    }
}
