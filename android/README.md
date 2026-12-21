# CarWithin Android（光阳 H150 专用精简版）

**简体中文** · [English](README.en.md) · [CarWithin 项目首页](../README.md)

本工程由 CarWithin Android 原有源码精简而来，只服务**光阳 H150（25 款）仪表投屏**：在同一台 Android 手机上运行本机 CarLife 车机端，接收 OPPO Car+、小米 CarWith、vivo Jovi InCar 或独立百度 CarLife+ 的 CarLife 画面，解码重绘后以 H.264 重新编码，通过 EasyConn/PXC TCP 协议发送到光阳 H150 仪表。

原始项目中的其他品牌/车型档位、蓝牙配网、车辆 BLE 配对、BMS 电池、局域网浏览器、应用内更新、赞赏支持、二维码配网和版本记录均已移除，只保留通用投屏能力与光阳 H150 所需的全部模块。

## 保留的功能

- **本机 CarLife 接收**：7 通道 CarLife 车机协议（握手、RSA/AES、画布协商、视频/音频/触控），支持 OPPO Car+、小米 CarWith、vivo Jovi InCar、独立百度 CarLife+ 与荣耀车联（实验）。
- **光阳 H150 输出**：`1600×700 / 30 FPS / 4 Mbps / H.264 Baseline` 配置，`EASYCONN_5G-` 热点名前缀匹配，P2P 或仪表热点连接，EasyConn TCP 会话（10920/10921/10922 监听，10930 唤醒，`0x10` 媒体协商，`0x70` 推流启动，`0x72` 逐帧拉取）。
- **投屏体验**：手机实时预览、触控回传、全屏沉浸式与右侧抽屉菜单、画中画悬浮窗。
- **连接辅助**：动态测试图、显示区域留白、P2P 扫描/重用已有连接、仪表热点核对、连接日志与诊断页。
- **画面与性能**：20/30/60 FPS 可选、高德完整地图与画布分辨率设置、锁屏保活提示、显示名称。
- **音频**：CarLife 媒体与导航提示由手机音频路由输出，可通过车机蓝牙播放。

## 使用步骤

1. 停车后安装并打开一次兼容的车联组件（如百度 CarLife+），完成授权。
2. 在应用首页点「启动本机 CarLife」，可按提示进入「设置 → CarLife → 本机车联组件」选择已安装组件。
3. 在「输出设置」选择仪表：扫描 P2P 设备（名称以 `EASYCONN_5G-` 开头）或在系统加入仪表热点后使用当前热点。首次按提示授予附近设备或位置权限。
4. 连接成功后可在「连接测试与投屏」先发送动态测试图确认链路，再点「投送 CarLife」。
5. 启动后按车联组件提示操作，再回到 CarWithin 查看预览或切换全屏。后续启动会尝试重连上次的仪表。

## 构建与测试

需要 JDK 21 和 Android SDK 37。在 `android/` 目录执行：

```bash
./gradlew :app:testDebugUnitTest --offline
./gradlew :app:assembleDebug --offline
```

Debug APK 位于 `app/build/outputs/apk/debug/`。应用包名 `com.example.carwithin`，applicationId `com.xmz28.carwithin`。

## 与原始项目的差异

| 项目 | 处理 |
| --- | --- |
| `InstrumentModel` | 只保留 `KYMCO_H150` 一个档位 |
| `StreamProfile` | 只保留 H.264 + FIT + `NS150GX_TCP`（EasyConn/PXC） |
| `TailingConnection` | 只保留 EasyConn 分支；RSA-2048 身份、唤醒包、控制/媒体命令、逐帧发送逻辑保持不变 |
| `MirrorSession` | 只保留 H.264 Surface/YUV 编码与 EasyConn 主循环 |
| `ProjectionService` / `MainActivity` | 移除电池/BMS、浏览器、车辆 BLE、多车型切换、更新/赞赏/历史/二维码等入口，页面收敛为首页、输出设置、设置、声音、车辆名称、关于、诊断与全屏 |
| 测试 | 保留通用与光阳相关测试（CarLife 协议、EasyConn 帧格式、编码/解码、画布、P2P 扫描过滤、连接引导等） |

已保存的旧偏好键名（`target_name_KYMCO_H150`、`target_mac_KYMCO_H150`、`hotspot_KYMCO_H150`、`output_area_KYMCO_H150`、`show_all_p2p_devices` 等）保持不变，覆盖安装可沿用光阳连接记忆。

## 许可

代码按仓库的 [AGPL-3.0](../LICENSE) 发布。复用模块和第三方声明见 [Android 第三方声明](THIRD_PARTY_NOTICES.md)。
