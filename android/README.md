# CarWithin Android（光阳 H150 专用精简版）

**简体中文** · [English](README.en.md) · [CarWithin 项目首页](../README.md)

本工程由 CarWithin Android 原有源码精简并重构而来，只服务**光阳 H150（25 款）仪表投屏**：在同一台 Android 手机上运行本机 CarLife 车机端，接收 OPPO Car+、小米 CarWith、vivo Jovi InCar 或独立百度 CarLife+ 的 CarLife 画面，解码重绘后以 H.264 重新编码，通过 EasyConn/PXC TCP 协议发送到光阳 H150 仪表。

原始项目中的其他品牌/车型档位、蓝牙配网、车辆 BLE 配对、BMS 电池、局域网浏览器、应用内更新、赞赏支持、旧版二维码配网和版本记录均已移除，只保留通用投屏能力与光阳 H150 所需的全部模块；新版 UI 重新引入了面向光阳仪表 Wi-Fi 二维码的扫码连接与热点手动配置。

## 保留的功能

- **本机 CarLife 接收**：7 通道 CarLife 车机协议（握手、RSA/AES、画布协商、视频/音频/触控），支持 OPPO Car+、小米 CarWith、vivo Jovi InCar、独立百度 CarLife+ 与荣耀车联（实验）。
- **光阳 H150 输出**：`1600×700 / 30 FPS / 4 Mbps / H.264 Baseline` 配置，`EASYCONN_5G-` 热点名前缀匹配，P2P 或仪表热点连接，EasyConn TCP 会话（10920/10921/10922 监听，10930 唤醒，`0x10` 媒体协商，`0x70` 推流启动，`0x72` 逐帧拉取）。
- **投屏体验**：手机实时预览、触控回传、全屏沉浸式与右侧抽屉菜单、画中画悬浮窗。
- **连接辅助**：扫码识别光阳仪表 Wi-Fi 二维码、扫描附近热点并用默认密码连接、P2P 扫描/重用已有连接、仪表热点核对、动态测试图、显示区域留白。
- **界面**：固定暗色红黑灰主题，首次启动三页引导（欢迎/权限/组件检查），主界面三 Tab（主页/控制台/设置），控制台内置 150dp 预览、132dp 固定高度日志与操作按钮网格。
- **画面与性能**：20/30/60 FPS 可选、高德完整地图与画布分辨率设置、锁屏保活提示、显示名称。
- **音频**：CarLife 媒体与导航提示由手机音频路由输出，可通过车机蓝牙播放。

## 工程结构

多模块 Gradle 工程，依赖方向由外向内（`:app` → `:feature:*` → `:core:*`），`core` 模块之间不出现反向依赖：

| 模块 | 职责 |
| --- | --- |
| `:app` | 薄壳：`CarWithinApp`、`AppContainer` 组合根、`MainActivity`（权限/窗口/系统 Intent）、`ProjectionService`（前台服务）、`CarLifeShortcutActivity`、Manifest/图标资源 |
| `:feature:projection` | 投影功能 UI 与展示层：`ProjectionViewModel`（MVI）、`ProjectionUiMapper`、`StatusTextMapper`、`ProjectionNavigator`、各 Screen、`PreviewView`、`FullscreenScreen` |
| `:core:designsystem` | 固定暗色红黑灰主题、排版、色板与通用组件（`SectionCard`、`SettingRow`、`AppTopBar`、`AppButton`、`StatusBadge`、`LogPanel`、`ProgressRing` 等）及共享图标 |
| `:core:session` | 用例编排与状态机：`ProjectionEngine`（单写者串行引擎）、`ProjectionState/Action/Effect`、`CarLifeInputController`、`LinkCoordinator`、`HotspotState`、`OutputSessionController/Runner` 与端口接口（含 `HotspotConnector`） |
| `:core:media` | 媒体管线：CarLife 解码/重绘、H.264 编码、测试图、预览源、音频路由与播放 |
| `:core:protocol` | 协议适配：vendor CarLife 链路、EasyConn/PXC 传输、帧节奏、热点/设备描述、光阳身份存储接口 |
| `:core:data` | 持久化：`KeyValueStore` 抽象、`SharedPreferences` 实现、设置/导航/宿主偏好与身份仓库（兼容旧键名） |
| `:core:platform` | Android 平台适配器：P2P 传输、热点探测/扫描连接（`AndroidHotspotConnector`）、宿主检测/拉起、高德导航、通知、权限、时钟与调度 |
| `:core:model` | 纯 Kotlin 领域模型：光阳 H150 规格、画布策略、流配置、连接模型（含 `InstrumentQrParser` 二维码解析）、错误与日志接口 |

## 使用步骤

1. 首次启动会进入引导：欢迎页 → 权限检查（按系统版本申请附近设备/精准定位与相机权限，锁屏保活）→ 组件检查（仅检查本机系统级车联组件，均可跳过）。
2. 主页点「配置连接」选择连接方式：「扫码连接」对准仪表盘上的 Wi-Fi 二维码自动识别 SSID 与密码；「手动配置」在连接设置中扫描附近热点，选择仪表热点后使用默认密码连接，也可管理 P2P 仪表与已保存连接。
3. 主页点「快速启动」（控制台也有同样的快速启动/停止按钮）；按提示打开兼容的车联组件（如 OPPO Car+、小米 CarWith、vivo Jovi InCar 或独立百度 CarLife+）。可在「设置 → 本机车联组件」切换。
4. 连接成功后控制台展示车联组件预览/状态引导、固定高度日志与操作按钮（快速启动/停止、全屏显示、悬浮窗、清除日志）。
5. 设置页可修改用户名、帧率、高德完整地图与画布分辨率与锁屏保活；车辆信息、本机车联组件、画面帧率、声音、画布分辨率与显示区域通过弹出对话框设置；并可进入连接设置、权限管理、组件检查与关于；「重新查看引导」可再次查看引导页。

## 构建与测试

需要 JDK 21 和 Android SDK 37。首次构建 Release 时如本机缺少 `lint-gradle`，可去掉 `--offline` 让 Gradle 下载构建工具。在 `android/` 目录执行：

```bash
# 全部模块单元测试（JVM）
./gradlew :core:model:testDebugUnitTest :core:protocol:testDebugUnitTest \
  :core:data:testDebugUnitTest :core:session:testDebugUnitTest \
  :core:media:testDebugUnitTest :feature:projection:testDebugUnitTest --offline

# 构建 Debug / Release APK
./gradlew :app:assembleDebug --offline
./gradlew :app:assembleRelease --offline

# 编译仪器测试（需连接设备运行）
./gradlew :app:compileDebugAndroidTestKotlin --offline
```

Debug APK 位于 `app/build/outputs/apk/debug/`，Release APK 位于 `app/build/outputs/apk/release/`。应用包名 `com.example.carwithin`，applicationId `com.xmz28.carwithin`。

## 架构与重构说明

架构设计见 [架构重构设计方案](../kymco-app/02-架构重构设计方案.md)，各阶段提交见 `refactor/android-architecture-v2` 分支：

- **状态与事件**：`ProjectionEngine` 以单写者 actor 串行处理 `ProjectionAction`，输出 `StateFlow<ProjectionState>` 与 `SharedFlow<ProjectionEffect>`；UI 通过 `ProjectionViewModel` 订阅并映射为 `ProjectionUiState`。
- **端口与适配器**：会话/输入/输出/平台/数据均通过端口接口解耦，Android 实现集中在 `:core:platform`、`:core:data`、`:app`。
- **显式状态机**：`CarLifeState`、`OutputState`、`LinkState`、`SessionPhase` 描述连接、协商、推流与失败状态。
- **依赖控制**：沿用现有 AndroidX/Compose、`SharedPreferences` 与手动依赖注入（`AppContainer`）；扫码功能仅新增纯 JVM 的 `com.google.zxing:core:3.5.3`，相机使用系统 `Camera` API，不引入 CameraX。

## 与原始项目的差异

| 原始实现 | 现在位置 |
| --- | --- |
| `InstrumentModel` | `core:model` 的 `InstrumentSpec` / `KymcoH150Spec` / `InstrumentCatalog`（只保留 `KYMCO_H150`） |
| `StreamProfile` | `core:model` 的 `StreamProfile`、`CanvasPolicy`（H.264 + FIT + `NS150GX_TCP`） |
| `TailingConnection` / `TailingProtocol` | `core:protocol` 的 EasyConn 连接与通道 + `core:data` 身份仓库；RSA-2048 身份、唤醒包、控制/媒体命令、逐帧发送逻辑保持不变 |
| `MirrorSession` | `core:session` 的 `OutputSessionRunner`/`OutputSessionController` + `core:media` 编码/解码管线 |
| `ProjectionService` / `MainActivity` | `:app` 薄壳（`CarWithinApp`、`AppContainer`、`MainActivity`、`ProjectionService`）+ `core:session` 的 `ProjectionEngine` + `feature:projection` 的 ViewModel 与页面 |
| `P2pController` / `InstrumentHotspot` / `LocalCarLifeHost` | `core:platform` 的 P2P、热点、宿主适配器 + `core:session` 的 `LinkCoordinator` + `core:model` 对应模型 |
| UI 页面与主题组件 | `feature:projection` 各 Screen + `core:designsystem` 主题与组件 |
| 测试 | 按模块迁移到 `core:*` 与 `feature:projection` 的 `src/test`（共 122 个 JVM 单元测试） |

已保存的旧偏好键名（`target_name_KYMCO_H150`、`target_mac_KYMCO_H150`、`hotspot_KYMCO_H150`、`output_area_KYMCO_H150`、`show_all_p2p_devices` 等）及偏好文件名（`projection`、`android_navigation`、`MainActivity`、`zeeho_identity_2048`）保持不变，覆盖安装可沿用光阳连接记忆。

## 许可

代码按仓库的 [AGPL-3.0](../LICENSE) 发布。复用模块和第三方声明见 [Android 第三方声明](THIRD_PARTY_NOTICES.md)。
