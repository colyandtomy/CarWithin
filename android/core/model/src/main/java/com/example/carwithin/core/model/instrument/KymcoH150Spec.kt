package com.example.carwithin.core.model.instrument

import com.example.carwithin.core.model.profile.StreamProfile

/** KYMCO H150 (2025, experimental): intersects the verified NS150GX EasyConn profile. */
object KymcoH150Spec : InstrumentSpec {
    override val id = "KYMCO_H150"
    override val title = "光阳 H150（25 款）"
    override val profile: StreamProfile = StreamProfile.kymcoH150()
    override val connectionMethod = "P2P 或仪表热点"
    override val setup =
        "结束光阳原厂应用投屏，打开仪表手机互联页，核对仪表显示的设备名和手机上的连接。"
    override val usesNamedAp = true
    override val usage: String = buildString {
        append("1　先在停车时操作\n安装并打开一次百度 CarLife+ 或兼容的系统车联组件，完成授权。")
        append("\n\n2　$title · $connectionMethod\n$setup")
        append("\n进入连接设置检查已有连接。扫描不到时，请检查附近设备权限、Wi-Fi 和系统定位开关。仅在核对设备地址后使用「显示全部 P2P 设备」。")
        append("\n若车机提供热点，可先在系统加入仪表 Wi-Fi，再返回确认热点。不要选择家庭或办公网络。")
        append("\n\n3　检查仪表\n连接后可先点「动态测试图」。仪表上图案持续变化，说明视频链路可用。点「停止测试」，回首页启动本机 CarLife。")
        append("\n\n启动与切换\n启动后按车联组件提示操作，再回到 CarWithin。手机预览只表示已收到画面，仪表还需连接。若只有测试图能显示，请检查车联组件和授权。")
    }

    override fun matches(name: String?): Boolean {
        val trimmed = name?.trim() ?: return false
        // The instrument's station hotspot is advertised as DIRECT-go-EASYCONN_5G-xxxx.
        val normalized = if (trimmed.startsWith("DIRECT-go-", ignoreCase = true)) {
            trimmed.substring("DIRECT-go-".length)
        } else {
            trimmed
        }
        return normalized.startsWith("EASYCONN_5G-", ignoreCase = true)
    }
}
