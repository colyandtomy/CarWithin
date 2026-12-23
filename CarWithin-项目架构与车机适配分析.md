# CarWithin 项目架构与多车机适配分析

> 分析日期：2026-12-18  
> 分析范围：仓库当前工作区（iOS 1.2.0 / Android 1.2.0 代码基线）  
> 说明：本文仅基于源码、构建配置和仓库文档做静态分析，未修改任何源码；文中“实车验证”状态均引自项目文档，不代表本次重新验证。

---

## 1. 项目整体架构

### 1.1 项目定位

CarWithin 是一个**在手机本地运行车载互联会话，再把画面投送到多种接收端**的工具：

- **iOS**：利用私有配件传输与协议栈，在 iPhone 本机模拟一台“无线 CarPlay 主机”，让 iOS 自己把 CarPlay 画面/音频输出给 App；App 再转发到浏览器、仪表、无线 CarLife 车机、CarLink 车机、AirPlay 接收端等。
- **Android**：利用系统内置的车联组件（OPPO Car+、小米 CarWith、vivo Jovi InCar、百度 CarLife+ 等）建立本机 CarLife 会话；CarWithin 在本机 `127.0.0.1` 上扮演 CarLife 车机端接收画面，再转发到兼容仪表、局域网浏览器等。
- 两端都附带只读 BMS 电池数据、车型预设包（`.cwprofile`）、诊断日志、OTA 检查等能力。

它**不是**一个 Flutter/React Native 式的跨平台项目，而是**同一仓库内两套原生客户端 + 同构架构 + 大量协议/逻辑互相移植**。

### 1.2 仓库目录

| 目录 | 作用 |
| --- | --- |
| `App/` | iOS 主应用：入口、界面、CarPlay 虚拟主机、各仪表输出、浏览器/车机输出、BMS、设置、Live Activity 等 |
| `Sources/TDSCarKitCore/` | Swift Package 核心库：iAP2、MFiSAP、PairVerify/PairSetup、RTSP、ScreenStream、AudioStream、VideoCodec、BMS 协议等 |
| `Sources/CTDSCarKitCrypto/` | C 语言密码学实现（内含 micro-ecc） |
| `Native/CarLinkDirect/` | Rust 实现的 ICCOA CarLink 直连组件，编译为 iOS 静态库 |
| `Vendor/OpenCfMotoKit/` | 引入的春风 PXC/EasyConn 协议核心（Swift） |
| `ProjectionWidget/` | iOS Live Activity / 灵动岛展示投屏状态和 BMS 摘要 |
| `android/` | Android 工程：Kotlin + Jetpack Compose UI、Java 协议/传输层、前台服务 |
| `docs/` | 车型连接步骤、协议分析、适配记录、预设包规范、`vehicles.json` 数据源 |
| `Examples/VehiclePresets/` | `.cwprofile` 声明式车型预设示例 |
| `Tools/` | 工程生成脚本（`generate_project.py`）、冒烟测试脚本、PCAP 分析工具、文档同步脚本 |
| `Tests/` | iOS 核心库单元测试 |
| `Legacy62Original/` | 极核旧款 6.2 寸协议快照，用于回归校验 |

### 1.3 分层架构

```mermaid
flowchart TB
  subgraph SRC["会话源 / 画面输入"]
    A1["iOS 虚拟 CarPlay 主机<br/>CoreAccessories + iAP2 + MFi + RTSP/AirPlay 接收"]
    A2["Android 本机 CarLife 车机端<br/>127.0.0.1:7240/8240/... 七通道"]
    A3["接收其他设备 / 投送到 iPad"]
  end

  subgraph CORE["会话与画面核心"]
    B1["NativeReceiver（iOS）/ ProjectionService（Android）<br/>会话状态、视频流、触控/按键、生命周期"]
    B2["解码 / 缩放 / 黑边 / BMS 叠加 / H.264 或 JPEG 编码 / 关键帧恢复"]
  end

  subgraph OUT["投屏输出适配器"]
    C1["两轮仪表协议族<br/>九号、台铃、极核、春风、凯越、本田、无极、升仕、钱江、张雪、首驱…"]
    C2["局域网浏览器<br/>HTTP(S) + WebSocket（fMP4/MSE 或 WebCodecs）"]
    C3["无线 CarLife 车机 / CarLink 直连 / AirPlay / iPad 接收"]
  end

  subgraph AUX["辅助能力"]
    D1["BMS 只读采集与电池卡片"]
    D2["诊断日志 / 车型预设 / OTA / 本地化 / Live Activity"]
  end

  SRC --> CORE --> OUT
  D1 --> CORE
```

### 1.4 iOS 侧架构

**技术组成**

- **UI**：`ReceiverViewController`（UIKit 主控制器，含模式切换、输出选择、设置页、状态与日志）+ 局部 SwiftUI（`SettingsUI`、`SupportViews`、`BMSCardPreviewView` 等）。
- **会话输入**：
  - `SameDeviceProbe`：通过 `DirectAccessoryTransport`（Objective-C，`objc_msgSend` 调用私有 `CoreAccessories.ACCTransportClient`）建立本机 iAP2 配件端点。
  - `Sources/TDSCarKitCore`：`IAP2`、`AccessoryMessages`、`MFiSAP`、`PairSetup`/`PairVerify`、`ScreenStream`、`AudioStream`、`RTSP`、`VideoCodec`、`AnnexB`、`OPACK`、`WebSocketFraming`、`AccessoryIdentity` 等。
  - `NativeReceiver`：在指定 Wi-Fi 地址和端口监听 TCP，完成 RTSP Pair-Verify、SETUP/RECORD，接收屏幕/音频流，并把同一份视频帧扇出到多个输出适配器；同时处理反向触控、旋钮/媒体键、Siri 等。
  - `CarPlayMediaSession`：处理 `SETUP` 的 110 主屏、111 副屏地图、100/101/102 音频流，管理事件/时钟通道、视频/音频端口。
  - `CarPlayInfo`：生成虚拟无线 CarPlay 主机的能力声明（显示屏、HID 设备描述符、音频格式、H.265 能力、OEM 图标等）。
- **输出适配器**：`NativeReceiver` 持有 `VideoOutputServer`、`CarLifeOutput`、`CarLinkDirect`/`CarLinkRelay`、`NinebotOutput`、`ZeehoOutput`、`Zeeho62Legacy`、`CfmotoOutput`、`TailingOutput`、`TailingSevenOutput`、`MotorcycleOutput`、`KoveOutput`、`Kove800XEYOutput`、`EylinkOutput`、`ZxMotoOutput`、`DeclaredJPEGOutput` 等。
- **平台辅助**：`BackgroundKeepAlive`（后台保活）、`CarPlayPictureInPicture`（画中画）、`ProjectionActivity`（Live Activity + 灵动岛）、`ANTBMSController`（只读 BMS）、`VehiclePresetStore`（预设包）。
- **构建**：`Package.swift`（SPM 核心库）+ `TDSCarKit.xcodeproj`（由 `Tools/generate_project.py` 生成/维护）+ `xcodebuild`。最低 iOS/iPadOS 16.0，arm64。

**iOS 数据流**

```mermaid
flowchart LR
  P["iPhone 系统 CarPlay 子系统"] -->|"iAP2 配件认证/识别、0x4301 启动会话"| S["SameDeviceProbe"]
  S -->|"请求无线 CarPlay 连到本机 address:port"| R["NativeReceiver TCP 监听"]
  R -->|"RTSP Pair-Verify / SETUP"| M["CarPlayMediaSession"]
  M -->|"ScreenStream 解密 ChaCha20-Poly1305"| F["Annex-B H.264/H.265 帧"]
  F --> V["VideoOutputServer"]
  F --> I["各仪表 Output（转码/封装/发送）"]
  F --> C["CarLifeOutput / CarLinkDirect / AirPlay"]
  I -->|"HID Report / 按键"| R
  R -->|"0x5200 等 HID 注入"| P
```

### 1.5 Android 侧架构

**技术组成**

- **UI**：`MainActivity`（Jetpack Compose，单一 Activity，含首页、输出、设置、全屏预览、画中画）。
- **长生命周期服务**：`ProjectionService`（`foregroundServiceType="specialUse"`）持有投屏状态 `ProjectionState`、仪表连接、CarLife 输入会话、浏览器服务、BMS 等。
- **输入**：
  - `LocalCarLifeHost`：枚举并启动本机车联组件（OPPO Car+ / 小米 CarWith / vivo Jovi InCar / 百度 CarLife+ / 荣耀实验）。
  - `vendor/carlife/CarLifeLink.java`：CarLife 车机端（HU）协议栈，连接本机 127.0.0.1 的 7 个端口，完成版本/身份/加密/视频初始化，接收 H.264 与音频，发送触控。
  - `CarLifeSession`（`ProjectionService` 内部类）：把 CarLife 帧分发给预览 `SurfaceAvcDecoder`、仪表 `H264Decoder`、浏览器 `BrowserMp4`，并处理音频路由（`CarLifeAudio`）。
- **连接与投屏输出**：
  - `P2pController`（Wi-Fi Direct）、`InstrumentHotspot`（仪表热点/AP）、`EasyConnBleLink`、`ThinkerRideBle`、`NinebotVehicleBle` 等负责发现/建链。
  - `InstrumentOutput` + `MirrorSession` + `StreamProfile` + 各协议类（`TailingConnection`、`YunmoConnection`、`ShouquConnection`、`ZxmotoConnection`、`Kove450RRConnection`、`ThinkerRideConnection` 等）。
- **其他**：`PanPreviewServer`/`LanPreviewServer` 浏览器预览、`Bms*` 只读 BMS、`AndroidUpdates` 更新、`TransportRecovery` 传输恢复。
- **构建**：Gradle Kotlin DSL，`compileSdk 37`、`targetSdk 36`、`minSdk 26`（Android 8.0），JDK 17 源码兼容；Jetpack Compose + Java 17。

**Android 数据流**

```mermaid
flowchart LR
  H["系统车联组件<br/>Car+ / CarWith / Jovi InCar / CarLife+"] -->|"用户在其界面点击连接"| L["车联组件内的 CarLife 手机端<br/>监听本机 7 个端口"]
  L <-->|"127.0.0.1:7240/8240/9240/9241/9242/9340/9440<br/>CarLife 握手/AES/H.264/触控"| K["CarLifeLink（车机端）"]
  K --> D["H264Decoder / SurfaceAvcDecoder"]
  D --> O["InstrumentOutput → MirrorSession"]
  O --> P["P2P / 热点 / 蓝牙已建链的仪表"]
  D --> B["LanPreviewServer / BrowserMp4"]
  O -.->|"MIUI/OPPO 音频路由兼容"| A["CarLifeAudio"]
```

### 1.6 共同设计特征

1. **输入与输出解耦**：输入（本机 CarPlay / 本机 CarLife / 外部接收端）只产出统一的 H.264 访问单元/解码帧；输出端各自负责缩放、编码、封包、发送、重连。
2. **按车型建模为 Profile**：每款仪表对应一个 Profile（画布尺寸、帧率、码率、编码格式、传输方式、发现规则、协议变体），而不是每款车复制一套完整流程。
3. **传输与协议隔离**：`PxcConnection`、`TailingConnection`、`YunmoConnection`、`ThinkerRideConnection`、`ShouquConnection` 等分别独立；共享层只复用编解码、缩放、JSON、CRC 等基础能力。
4. **持久化 ID 与展示顺序分离**：iOS 的 `HeadUnitOutput` 用整数编号持久化（`headUnitOutputV2`），展示顺序由 `menuOrder` 单独控制；Android 用枚举名保存。新增车型只能追加/新增，不能重排旧编号或改名。
5. **实验档与实车验证分离**：未实车验证的档位统一加“（实验）”后缀，文档明确区分“协议模拟通过 / 编译通过 / 实车出画”。

---

## 2. 如何实现 iOS / Android 跨平台

### 2.1 结论

**不是代码级共享的跨平台框架，而是“双端原生 + 同构架构 + 端口移植”。**

| 维度 | iOS | Android |
| --- | --- | --- |
| 语言/UI | Swift + UIKit（局部 SwiftUI）+ Objective-C + C + Rust | Kotlin（Compose）+ Java |
| 画面来源 | 本机模拟无线 CarPlay 主机 | 本机 CarLife 车机端（依赖系统车联组件） |
| 输出目标 | 仪表、浏览器、无线 CarLife、CarLink、AirPlay、iPad | 仪表、局域网浏览器 |
| 连接方式 | 只能加入仪表 Wi-Fi 热点（或 BLE 辅助） | Wi-Fi Direct（P2P）、仪表热点（AP）、BLE 辅助 |
| 工程形态 | Xcode 工程 + Swift Package 核心库 + Rust 静态库 | 单模块 Android 应用，纯 Gradle |
| 后台保活 | 音频会话、画中画、Live Activity、本地网络 | 前台服务 `ProjectionService` + 通知 |

### 2.2 共享/复用的实际方式

1. **架构同构**：两端都有“会话源 → 帧分发 → Profile/Transport 输出 → 反向触控/按键”的分层；类名、概念、状态机基本一一对应。
2. **代码移植而非共享**：
   - Android 的 `YunmoConnection`/`YunmoProtocol`、`ThinkerRideConnection`/`ThinkerRideProtocol`、`Kove450RRConnection`、`ShouquConnection`、`NinebotBleProtocol`、`BmsMeterProtocols`、`BrowserMp4` 等均注明由 iOS 版本移植/适配；`NinebotProtocol` 来自 iOS 抓包推导。
   - iOS 的 `CarLifeOutput` 移植自 OpenXPlay-Stream 的 Kotlin CarLife 实现；Android 的 `CarLifeLink` 派生自 CarNine（Apache-2.0）。
   - 协议资料与测试向量通过 `docs/`、`Tools/` 在两端的测试用例中复用。
3. **平台能力互补**：
   - iOS 端独有 `NativeReceiver`/`SameDeviceProbe` 的 iAP2 + MFi + RTSP 接收栈，这是 Android 无法复用的系统级能力。
   - Android 端独有 `P2pController` 的 `WifiP2pManager` 组网、系统车联组件启动、CarLife 音频捕获路由、前台服务常驻。
4. **功能取舍**：iOS 没有 Wi-Fi Direct，因此 Android 能通过 P2P 连接的九号 4.3/5/7 寸、台铃 4.3 寸等，在 iOS 上需要“加入仪表热点/依赖仪表热点或官方 App”的方式；同理部分 Android 实验档在 iOS 上未提供或不适用。
5. **统一数据与文档**：`docs/data/vehicles.json` 是车型表数据源，`Tools/sync_vehicle_docs.py` 同步 README；两端共用同一套车型命名、连接步骤与限制描述。

### 2.3 跨平台的核心难点及处理

- **“CarPlay”无法在 Android 上运行** → Android 改用百度 CarLife 生态，并通过系统内置车联组件建立本机 CarLife 会话。
- **iPhone 不能做 Wi-Fi Direct Group Owner 接入** → iOS 端只支持“手机加入仪表热点/路由器共网”，并在说明中明确限制。
- **系统后台限制不同** → iOS 用音频会话/画中画/后台模式保活；Android 用带通知的前台服务。
- **协议实现语言不同** → 以协议文档、抓包样本、模拟仪表和单向测试向量保证行为一致，而不是强行共用运行时。

---

## 3. 如何适配多款车机投屏

这里的“车机”在项目中包含两类目标：

1. **两轮车仪表**（主要适配对象）：通过 Wi-Fi 热点/P2P/BLE 与手机直连，接收视频帧。
2. **四轮车机 / 大屏接收端**：无线 CarLife、CarLink（ICCOA）、AirPlay、局域网浏览器、iPad 接收。

### 3.1 统一的 Profile 抽象

**iOS**

- `MotorcycleProfile`：枚举每款车型，提供 `title`、是否实验、默认分辨率/帧率、`Transport`（`easyConn`/`yunmo`/`thinkerRide`/`shouqu`/`erya`/`kove24`/`kove450RRH264`/`kove800XEY`）、默认 IP、连接说明、`pxcProfile` 等。
- `TailingDisplayProfile`：台铃/极核（含 SE+、AE2、AE4i、AE5i、AE3）的显示与媒体协商策略：`preferredSize`、`panelSize`、`outputSize(for:)`、码率倍率、编码画质偏好。
- `ReceiverConfiguration`：运行时会话配置，将所有输出目标地址、尺寸、帧率、编码、音量/触控/画幅参数汇总传给 `NativeReceiver`。
- 独立档位输出：`NinebotOutput.Mode`（4.3/5/7 寸）、`CfmotoProfile`（5 寸/6.2 寸）、`EylinkProfile`、`VehiclePreset`（声明式预设）等。
- `HeadUnitOutput`（`ReceiverViewController` 内）：维护持久化编号、菜单展示顺序、各档位到 `MotorcycleProfile`/`TailingDisplayProfile`/`NinebotOutput.Mode` 的映射。

**Android**

- `InstrumentModel`：每款车型一个枚举项，绑定一个 `StreamProfile` 和若干能力标记（是否支持 P2P、是否命名热点、是否蓝牙配网、默认网关等）。
- `StreamProfile`：`width/height/fps/bitrate/rotation/Scale/Codec(JPEG/H264)/jpegQuality/Transport`，其中 `Transport` 枚举区分 `DIRECT`、`KCP`、`TAILING_TCP`、`ZEEHO_TCP`、`YUNMO_TCP`、`THINKER RIDE_TCP`、`EASYCONN_TCP`、`PXC_LEGACY` 等 30 余种变体。
- `InstrumentOutput` + `MirrorSession`：根据 `Transport` 分派到对应连接实现，并统一处理编码、推流节奏、ACK、停止和重连。

### 3.2 连接发现与建链方式

| 方式 | 代表车型 | iOS | Android |
| --- | --- | --- | --- |
| 仪表热点（Named AP） | 极核、首驱、张雪、春风部分、本田、赛科龙等 | 用户手动加入 Wi-Fi，App 核对 SSID/网关 | 加入热点后按 SSID/网关校验；也支持 P2P |
| Wi-Fi Direct（P2P） | 九号 4.3/5/7 寸、台铃 4.3、部分无极/钱江 | 不支持 | `P2pController` 扫描、校验设备名/MAC、建组 |
| mDNS 发现 | EasyConn（春风/本田等）、部分车型 | 尝试 `_EasyConn._tcp.`，失败回退网关 `.1` | 同样支持 mDNS 或网关 `.1` |
| BLE 配网/唤醒 | ThinkerRide、EasyConn BLE、凯越 24 款、九号车辆唤醒 | CoreBluetooth 扫描/配对/写入 | Android BLE 扫描/配对（权限模型不同） |
| 二维码 | 春风 800MT-X 等 | 设置页扫码导入 Wi-Fi/地址 | 支持部分车型二维码/配网码 |
| 手动 IP/端口 | 大多数实验档 | 地址栏可填真实 IP/端口（Erya 等） | 主机热点的网关栏可手动填写 |

### 3.3 协议族与输出适配器

| 协议族 | 传输/编码特征 | iOS 实现 | Android 实现 |
| --- | --- | --- | --- |
| 九号 4.3/5/7 寸 | UDP 私有 RTP（5/4.3 寸）或 KCP/UDP 5012（7 寸）；H.264/JPEG | `NinebotOutput` + `NinebotProtocol` + `NinebotKCPVideo` | `MirrorSession` DIRECT/KCP + `Kcp.java` |
| 台铃 4.3/7 寸 | TCP + JPEG 拉帧 / PXC | `TailingOutput`、`TailingSevenOutput`、`TailingConnection` | `TailingConnection`（`TAILING_TCP`） |
| 极核 6.2 寸旧版 | 独立 PXC 媒体协商 + H.264 | `Zeeho62Legacy`（有原始快照对照） | `TailingConnection`（`ZEEHO_TCP`） |
| 极核 SE+/AE2/AE4i/AE5i/AE3/AE6 | PXC 媒体协商，按上报尺寸 H.264 编码 | `ZeehoOutput` + `TailingDisplayProfile` | `TailingConnection` + `StreamProfile.acceptsMediaSize` |
| 春风/本田/贝纳利/无极/升仕/钱江等 EasyConn/PXC | TCP 10922/10921/10920 + 10930 探测；H.264 | `CfmotoOutput`、`PxcConnection`、`MotorcycleOutput`（`.easyConn`） | `TailingConnection`（`EASYCONN_TCP` 及多个变体） |
| 凯越 625X / 莫里尼 X-Cape | TCP 8200/Yunmo JPEG 协商 + ACK 窗口 2 | `YunmoConnection` + `YunmoProtocol` | `YunmoConnection` |
| 凯越 ThinkerRide | BLE 配置 + 三 TCP 通道 + H.264 | `ThinkerRideConnection`/`ThinkerRideBLE` | `ThinkerRideConnection` + `ThinkerRideBle` |
| 凯越 450RR/800X/Erya 系 | Erya/EYLink TCP 11111/11113；JPEG 或 H.264 | `MotorcycleOutput` + `EryaConnection`、`Kove450RRConnection`、`Kove800XEYOutput` | `Kove450RRConnection`、`MirrorSession` 分支 |
| 张雪 EYLink/ZXMoto | TCP + H.264/私有封包 | `ZxMotoOutput`、`ZxMotoSocket` | `ZxmotoConnection`、`Zxmoto500rr` |
| 首驱 | 双向控制端口 + 逐帧拉取 JPEG / H.264 | `ShouquConnection` + `ShouquProtocol` | `ShouquConnection` |
| 声明式自定义仪表 | `.cwprofile`：TCP/UDP 控制模板 + UDP 分片 JPEG/H.264 | `DeclaredJPEGProtocol` + `DeclaredJPEGOutput` + `VehiclePresetStore` | 无对应预设引擎（仅 iOS 支持导入 `.cwprofile`） |
| 无线 CarLife 车机（作为车机端） | 7 个 TCP 端口 + UDP 7999 发现；H.264 + 触控 | `CarLifeOutput` | 无（Android 是反向作为本机 CarLife 车机端） |
| CarLink（ICCOA） | 私有局域网直连、六位配对码 | `CarLinkDirect` + Rust `lib.rs` | 无 |
| AirPlay | HTTP Live Streaming 分段 + 触控（实验） | `VideoOutputServer` 的 HLS 路径 | 无 |
| 局域网浏览器 | HTTP/HTTPS + WebSocket，fMP4/MSE 或 WebCodecs | `VideoOutputServer` + `BrowserReceiverPage` | `LanPreviewServer` + `BrowserMp4` |

### 3.4 统一的媒体处理管线

1. **源帧获取**：CarPlay 源通常是 1280×720 或按仪表 Profile `planDisplay` 生成的画布；CarLife 源为宿主协商的画布（如 848×480）。
2. **按输出选型**：
   - H.264 仪表：解码 → 按目标尺寸缩放/等比适配/黑边（`Scale.FIT/CROP/STRETCH`，iOS 有 `DisplayViewArea` 边距）→ VideoToolbox（iOS）/ MediaCodec（Android）重编码 → Annex-B 封装。
   - JPEG 仪表：解码 → 缩放 → ImageIO/Bitmap JPEG（限定质量、帧大小）→ 私有分片。
   - H.264 直通：支持直传的车型直接用源 Annex-B（需处理 SPS/PPS 与关键帧）。
3. **叠加层**：可选 BMS 电池卡片合成到画面（九号、极核等支持的仪表）。
4. **拥塞与节奏**：
   - 只保留最新 JPEG、丢 dependent P 帧并等待下一个 IDR；
   - 固定帧间隔发帧、发送队列/积压保护；
   - 关键帧恢复：解码失败、丢参考帧、输出重连后向 iPhone CarPlay 事件通道请求关键帧。
5. **反向通道**：
   - 触控/滑动映射为 CarPlay HID Report 或 CarLife Touch 消息；
   - 部分车型支持车把按键透传（如极核 AE6 Pro）；
   - 心跳、时间同步、媒体配置确认、ACK、退出/停止唤醒由各自 `Connection` 负责。
6. **生命周期**：停止/切档清理旧会话；断线重连按车型策略执行（如凯越 450RR 的 `Kove450RRRecovery` 三段重试、30 秒预算；九号等待导航恢复；春风/极核的自动重连探测）。

### 3.5 兼容性治理

- **实验标记**：`MotorcycleProfile.isExperimental`、菜单标题“（实验）”，避免把协议模拟当实车验证。
- **预设包**：`docs/vehicle-presets.md` 定义 `.cwprofile` v1：可复用内置引擎或声明式 TCP/UDP 模板；支持 GitHub 链接导入、版本递增、SHA-256 校验、自动更新安全门禁（地址/端口/规则变化必须手动确认）。
- **可诊断性**：`DiagnosticLogStore`（iOS，有界本地日志）、Android `record()` 状态日志；日志避免记录密钥/原始身份信息。
- **回归资产**：`Legacy62Original` 协议快照、`Tools/test_*.sh` 模拟仪表、`Tests/TDSCarKitCoreTests`、Android `src/test` 与 `androidTest`。

---

## 4. 调用 CarPlay、Car+ 等组件的逻辑

### 4.1 iOS：不是调用 CarPlayKit，而是在本机“自建一台无线 CarPlay 主机”

CarWithin 使用的是**私有 CoreAccessories 传输 + 公开协议逆向实现**，不是 Apple 公开的 CarPlay 框架。核心链路如下：

1. **准备身份**
   - App 从 Keychain 或内置资源加载 MFi 配件身份（`certificate.p7b`、`leaf.cer`、`private.x963`），`AccessoryIdentity` 用 ECDSA P-256 做自检和签名。
   - 没有有效 MFi 身份时无法通过配件认证（`AccessoryIdentityStore.load()` / `loadFromBundle()`）。

2. **建立本机配件传输**
   - `SameDeviceProbe.start` → `DirectAccessoryTransport.startWithIdentifier:transportType:2`。
   - `DirectAccessoryTransport.m` 通过 `objc_msgSend` 反射调用 `/System/Library/PrivateFrameworks/CoreAccessories.framework` 的 `ACCTransportClient`：
     - `createConnectionWithType:andIdentifier:` 创建本地 iAP2 连接；
     - `createEndpointWithTransportType:andProtocol:andIdentifier:andDataOutHandler:forConnectionWithUUID:publishConnection:` 发布 endpoint；
     - 写入用 `processIncomingData:forEndpointWithUUID:`。
   - 随后发送 iAP2 在线探测（presence）与 SYN，建立 iAP2 会话。

3. **iAP2 认证与识别**
   - `SameDeviceProbe.handle`：
     - `0xAA00` → 回 `0xAA01` 证书链；
     - `0xAA02` → 回 `0xAA03` 对挑战的签名（MFiSAP/ECDSA）；
     - `0xAA04` 认证被拒；`0xAA05` 认证通过；
     - `0x1D00` → 回 `0x1D01` 配件识别信息（名称、型号 `CP-Receiver-1`、USB/Bluetooth/WiFiCarPlay 传输声明、MAC 等）；
     - `0x1D02` 识别通过；`0x1D03` 识别被拒；
     - `0x4300` → iOS 通知 CarPlay 可用传输，随后发送 `0x4301` 启动会话请求。

4. **请求 CarPlay 会话**
   - `AccessoryMessages.startSession(address:port:deviceID:wifi:)`：
     - 参数 0：本机地址；
     - 参数 1：Wi-Fi 组（SSID、密码、信道、地址、安全标志），告诉 iOS 连到哪个无线网络；
     - 参数 2：端口；
     - 参数 3：deviceID；参数 5：版本 `509.11`。
   - iOS 系统 CarPlay 子系统收到请求后，**在手机内部通过环回/本机网络**连接到 `NativeReceiver` 监听的地址和端口（默认 7000，实际端口由监听结果回填）。

5. **接收端（CarWithin）协议栈**
   - `NativeReceiver` 监听 TCP，处理 RTSP `OPTIONS`/`SETUP`/`RECORD` 等；`PairVerify` 完成 AirPlay 风格配对验证，导出媒体密钥。
   - `CarPlayMediaSession.SETUP`：
     - 110 主屏屏幕流：建立 TCP 监听，返回 `dataPort`；
     - 111 副屏地图：仅开启“副屏纯地图”时协商；
     - 100/101/102 音频流：`CarPlayAudio` 处理 PCM/Opus/AAC，必要时送本机扬声器或浏览器。
   - 视频流通过 `ScreenStream` 解密：ChaCha20-Poly1305，nonce 计数器逐帧递增，header 作 AAD；配置记录（avcC/hvcC）转为 Annex-B 参数集；视频帧以 Annex-B 访问单元输出给 `NativeReceiver`。

6. **触控、按键与状态注入**
   - `CarPlayInfo` 声明 4 个 HID 设备（触控、旋钮、媒体键、电话键）及描述符。
   - 用户在本机/浏览器/仪表界面触控时，经 `TouchSlots` 归一化为 `CarPlayInfo.touchReport`，再通过 `CarPlayMediaSession` 的 iAP2 HID 注入回 iPhone。
   - 主页/返回/选择/播放控制/Siri 等使用 `CarPlayControl` → `pressHID`/`requestSiri`。
   - 屏幕亮暗、日夜模式等通过事件通道下发。

7. **音频与系统集成**
   - `CarPlayAudio` 使用 `AVAudioEngine`/`AVAudioSession` 播放 CarPlay 音频；声音默认走手机扬声器或蓝牙。
   - `BackgroundKeepAlive` 维持音频会话避免后台被挂起；`CarPlayPictureInPicture` 支持画中画；`ProjectionWidget` 用 Live Activity/灵动岛显示状态与 BMS。

**要点与风险**

- 依赖私有 `CoreAccessories` API 和有效 MFi 身份，属于非官方兼容实现；iOS 版本升级后可能失效（README 也说明“使用 iOS 私有接口，系统升级后可能需要重新验证”）。
- 需要自签名安装（非 App Store），并保留 Bundle ID/签名以覆盖升级。
- 触控/按键/音频均可能受系统策略影响，iOS 16 有专门的兼容分支（`usesLocalIOS16Compatibility`、`useUptimeClock` 等）。

### 4.2 Android：调用系统车联组件（Car+ / CarWith / Jovi InCar / CarLife+）

Android 端没有 CarPlay 能力，改为复用系统车联组件建立本机 CarLife 会话。它**不绑定/反射调用组件内部 API**，只做两件事：**启动组件界面** + **在本机以 CarLife 车机端身份接入**。

1. **识别已安装宿主**
   - `LocalCarLifeHost.installed()` 通过 `PackageManager` 检查包名：
     - `OPPO Car+` → `com.oplus.ocar`
     - `小米 CarWith` → `com.miui.carlink`
     - `vivo Jovi InCar` → `com.vivo.carlauncher`（要求同时安装 `com.baidu.carlife.vivo`）
     - `百度 CarLife+` → `com.baidu.carlife`
     - `荣耀车联（实验）` → `com.hihonor.auto`
   - 设置中可手动指定首选宿主；未指定时优先非荣耀宿主。

2. **启动宿主界面**
   - `LocalCarLifeHost.launch()` 按包名尝试启动组件导出的 Activity / Action：
     - OPPO：`com.oplus.ocar.CarlifeActivity`，否则 `getLaunchIntentForPackage`；
     - 小米：`com.miui.carlink.castfwk.usb.CarlifeAdbActivity` → `miui.intent.action.UCAR_CONNECT_SETTINGS` → `com.carwith.launcher.settings.phone.UCarScreenSettingsActivity` → 启动器；
     - vivo：`vivo.carlauncher.intent.action.CARLIFE_WLAN` 等；
     - 百度：`com.baidu.carlife.CarlifeActivity`；
     - 荣耀：启动器 + 提示用户操作。
   - 之后由用户在宿主 App 内按提示点击连接（CarWithin 不替用户点击，也不申请无障碍/自动化权限）。

3. **按宿主差异配置 CarLife 车机端**
   - `LocalCarLifeHost` 带三个协议特征：
     - `protocolMinor`：OPPO 4.0、小米 4.1；
     - `defersChannels`：小米在收到车机版本前不开放 VIDEO..DATA 通道；
     - `officialDeviceInfo`：小米 `0x18003` 后的 `CarlifeDeviceInfo` 字段编号按官方格式。
   - `CarLifeSession` 创建 `CarLifeLink` 后调用 `configureHost(...)`。

4. **本机 CarLife 连接与握手**
   - `CarLifeLink` 作为**车机端（HU）客户端**，依次连接 `127.0.0.1` 的 7 个端口：

     | 通道 | 端口 | 头长 |
     | --- | --- | --- |
     | CMD | 7240 | 8 |
     | VIDEO | 8240 | 12 |
     | MEDIA | 9240 | 12 |
     | TTS | 9241 | 12 |
     | VR | 9242 | 12 |
     | TOUCH | 9340 | 8 |
     | DATA | 9440 | 8 |

   - 握手：版本协商（`98305/65538`）→ 车机信息 → 手机挑战/证明（`98376/65609`）→ RSA 公钥交换 → AES 会话密钥（ECB/PKCS5 加密 body）→ 视频初始化（`98311/65544`，宽高 fps）→ 开始推流（`98313`）→ 帧数据（`131073`）。
   - 手机端（车联组件内的 CarLife）是监听方，CarWithin 是连接方；这与 iOS 的 `CarLifeOutput`（CarWithin 监听 7 个端口等待车机连接）正好相反。

5. **画面、音频、触控**
   - `CarLifeLink` 解密得到 Annex-B H.264 帧，`CarLifeSession` 分发给：
     - 预览 `SurfaceAvcDecoder`；
     - 仪表 `H264Decoder` → `InstrumentOutput`/`MirrorSession` → 仪表；
     - 浏览器 `BrowserMp4`/`LanPreviewServer`。
   - 触控通过 `CarLifeLink.touch(action, x, y)` 发送 `MSG_TOUCH_DOWN/UP/MOVE` 到 TOUCH 端口。
   - `CarLifeAudio` 处理媒体/导航音频：在 OPPO/vivo 上尝试路由到物理输出避免回采；小米 CarWith 走 `USAGE_ASSISTANCE_NAVIGATION_GUIDANCE` 并排除采集；支持随画面送浏览器。
   - 若宿主启动后很快重置连接（三星等场景），有一次性重试逻辑（`retryStarterRestart`）。

6. **适配限制**
   - 依赖宿主组件版本、系统权限和厂商行为；不同 ROM/组件版本端口可能不兼容。
   - 荣耀内置 `com.baidu.carlife.honor` 是无线转换盒端，不能作为同机宿主，需要单独的 `com.hihonor.auto` 宿主。
   - 应用需要 `QUERY_ALL_PACKAGES` 替代 `<queries>` 声明上述包名（见 `AndroidManifest.xml`）。

### 4.3 其他“调用”路径

- **iOS 输出到无线 CarLife 车机**：`CarLifeOutput` 反向作为车机端服务，监听 `7240/8240/9240/9241/9242/9340/9440`，通过 UDP 7999 宣告/应答；等待车机 CarLife App 连接；完成握手后发送 H.264 并接收触控。
- **CarLink 直连**：`CarLinkDirect` 调用 Rust 静态库 `cw_clink_open/append/...`，处理配对码、替换配对、视频格式与触控。
- **AirPlay**：`VideoOutputServer` 提供 HLS 播放列表/分片，iPhone 作为源端等待接收端拉流（实验）。
- **浏览器**：`VideoOutputServer` HTTP/HTTPS + WebSocket 推 fMP4（MSE）或裸帧（WebCodecs）；页面同时回传触控/按键。

### 4.4 对比

| 项 | iOS | Android |
| --- | --- | --- |
| 会话来源 | 本机模拟无线 CarPlay 主机 | 系统车联组件内的本机 CarLife 手机端 |
| 关键系统接口 | 私有 `CoreAccessories` + iAP2 + MFi 身份 + RTSP/AirPlay 媒体协议 | 无系统隐藏 API；`PackageManager` 启动宿主 Activity + 本机 TCP CarLife 协议 |
| 角色 | CarPlay 接收端（车机侧）/ CarLife 发送端（车机侧） | CarLife 接收端（车机侧） |
| 用户前置条件 | 有效 MFi 身份签名安装；保存 Wi-Fi 名称/密码 | 安装兼容的车联组件；在组件内确认连接 |
| 主要风险 | 私有 API 随 iOS 升级失效；需要自签名 | 厂商组件兼容性/版本差异；后台与音频路由限制 |

---

## 5. 适配新车机型号的正确逻辑

以下是结合项目现有代码组织、文档流程与踩坑记录总结出的“标准作业流程”。核心原则：**先取证、再分类、优先复用、隔离差异、模拟验证、实车验收、最后才去掉“实验”标记**。

### 5.1 全流程总览

```mermaid
flowchart TD
  A["0. 明确车型/年款/仪表固件/屏幕尺寸/连接方式"] --> B["1. 取证：抓包/原厂 App 反编译/协议资料/实车日志"]
  B --> C{"2. 协议是否落在声明式预设边界?"}
  C -->|"是"| D["3A. 写 .cwprofile 预设包<br/>无需改代码，实车验证后发布 Release"]
  C -->|"否"| E{"3. 是否属于已有协议族?"}
  E -->|"是"| F["3B. 复用现有引擎：新增/调整 Profile 与变体开关"]
  E -->|"否"| G["3C. 新增协议实现 + 连接类 + Output 适配器"]
  F --> H["4. 双端注册：iOS 枚举/菜单/映射；Android 枚举/Profile/发现规则"]
  G --> H
  D --> I["5. 协议单测 + 模拟仪表联调 + 回归旧档位"]
  H --> I
  I --> J["6. 编译/安装 + 实车验收矩阵"]
  J --> K["7. 文档/车辆表/本地化/许可证/诊断"]
  K --> L["8. 通过实车验收后去除“实验”标记"]
```

### 5.2 第 0 步：明确范围与平台

先确认并记录：

- 品牌、车型、年款、仪表固件版本、屏幕分辨率/方向、面板物理尺寸；
- 手机如何与仪表组网：仪表热点（AP）、Wi-Fi Direct（P2P）、路由器共网、BLE 配网/唤醒；
- 原厂 App 名称、包名、是否会占用端口/后台常驻；
- 目标平台：iOS、Android，还是两者都要。**iOS 与 Android 的网络能力不同，必须分别评估**（例如纯 Wi-Fi Direct 方案在 iOS 上不可用）。

### 5.3 第 1 步：取证与协议画像

至少拿到以下证据链路：

1. **抓包**：原厂 App 与仪表/车机之间的 PCAP；区分控制端口与视频端口、TCP/UDP、握手顺序、心跳周期、分片格式。项目里 `Tools/analyze_kove450rr.py` 是 PCAP 重组分析示例。
2. **原厂 App 逆向/资料**：APK/JAR 反编译定位协议类、默认端口、认证算法、媒体协商字段；第三方开源实现（如 MOTO-HUB/TFTnavi/OpenXPlay）要固定 commit 并核对许可证。
3. **仪表侧行为**：广播/热点名称规则、mDNS 服务、身份校验（HUID/包名/签名）、时间同步、分辨率/帧率/编码字段、逐帧拉取还是推送、ACK/校验和、停止/退出语义。
4. **实车日志**：确认状态机每一步是否真实发生（TCP 连接成功 ≠ 握手成功 ≠ 出画）。

### 5.4 第 2 步：选择适配路径

#### 路径 A：声明式预设 `.cwprofile`（优先，零代码）

适用条件（严格对照 `docs/vehicle-presets.md`）：

- 控制通道为单条 TCP 或单端口 UDP；视频为单向 UDP 数据报分片（总长 ≤ 1472 字节）；
- 编解码为有界 JPEG、H.264 Baseline 重编码或本机 H.264 直传；
- 不需要动态挑战签名、私有加密、KCP/TCP 视频流、H.265 转码、自定义脚本；
- 不需要仪表触控回传/音频通道（声明式仅单向输出画面）。

做法：

1. 复制 `Examples/VehiclePresets/example.declared-jpeg.cwprofile` 或九号声明式示例；
2. 填写 `id`（小写字母/数字/`.`/`-`）、`revision`、`name`、`engine`、`address`、`controlPort`/`videoPort`、`protocolRules`（`start`/`heartbeat`/`end`/`output`/`packetHeader`/`packetTrailer` 等）；
3. 用 `python3 -m json.tool` 校验；在 iPhone 上导入并核对弹窗中的地址/端口/规则；
4. 实车验证后发布到 GitHub Release 并附 `updateRepository`；
5. 在 `docs/vehicle-presets.md`/README/官网车型表更新来源与验证范围。

> 注意：声明式预设不能做认证签名、加密、KCP、TCP 视频、触控回传；超出边界要走路径 B/C。

#### 路径 B：复用已有协议族（只加 Profile/变体）

适用于与现有协议同族、但尺寸/端口/身份字段/心跳/媒体参数不同的仪表：

- **EasyConn/PXC 族**（春风、本田、升仕、无极、钱江、贝纳利等）：复用 `MotorcycleOutput`/`PxcConnection` 或 Android `TailingConnection`，通过 `PxcProfileOptions`/`StreamProfile.Transport` 开关差异：
  - 探测包名、`phoneOs`、`versionCode`、身份回显字段；
  - `SWITCH_FRONT`、`0x10040`、`0x10450` 时间同步、通用应答；
  - 媒体配置字段、编码器字段回显、fps 兜底、帧尾时间戳、扩展位；
  - 初始画布/协商尺寸校验、显示区域/边距、码率与 G.O.P。
  - **不要修改旧档位的默认值**；把差异收敛到新变体/新配置，避免回归（参考 NS125LA 适配：旧 Profile 全部走 `PxcProfileOptions.standard`）。
- **极核 PXC 媒体族**：新增 `TailingDisplayProfile` case（或复用 AE2/SE+ 适配规则）时，明确 `preferredSize`、`panelSize`、`outputSize(for:)` 的边界校验（偶数宽高、范围、横竖屏）与码率倍率。
- **Yunmo/ThinkerRide/Erya/Shouqu/EYLink 等**：复用对应连接类，只新增 Profile 配置项；若协议字段有代差，新增变体枚举而非修改共享状态机。
- **九号**：`NinebotOutput.Mode` 增加尺寸/模式，或通过内置引擎预设引用（`ninebot-five-v1`/`ninebot-seven-v1`）。

#### 路径 C：新增协议适配器

当协议不属于现有族时，按“最小独立实现”新增：

**iOS 侧文件结构**

- `App/<品牌/协议>Protocol.swift`：纯报文编解码、校验、常量（可进 SPM/单元测试）。
- `App/<品牌/协议>Connection.swift`：socket 生命周期、握手、收发、超时、取消、重连。
- `App/<品牌/协议>Output.swift`（或复用 `MotorcycleOutput` 的解码/缩放/编码管线）：接收 CarPlay 帧 → 解码/缩放 → 编码 → 调用 Connection 发送；处理关键帧恢复、背压、BMS 叠加（如支持）。
- 在 `MotorcycleProfile` 增加 case（或独立 enum）及 `Transport` 分支，配置：
  - `title`、`isExperimental`、`width/height/fps`、`defaultAddress`、`instructions`、`detail`；
  - `pxcProfile`/专用 profile 参数、是否支持触控/车把键、是否有 mDNS/BLE。
- 在 `ReceiverViewController` 的 `HeadUnitOutput` 中：
  - **追加** rawValue（绝不能复用/重排旧数值）；
  - 加入 `menuOrder`（只影响展示顺序）；
  - `title` 返回名称（实验档加“（实验）”）；
  - `motorcycleProfile`（或对应映射）指向新 case；
  - 若需要新增设置项，在 `configureDisplay` 写入 `ReceiverConfiguration`，并新增 UI 字段/持久化键；
  - 注意 `usesInstrumentWiFi`、`audioRequiredForInstrument`、`displayArea`、`instrumentPhoneInfo` 等标志是否需要覆盖。
- 在 `ReceiverConfiguration` 增加所需字段（地址、端口、蓝牙 ID 等）。
- 在 `NativeReceiver.start` 中启动 Connection/Output，在帧分发处把视频帧 `append` 给 Output；在 `stopOnQueue` 中停止；必要时处理 “仍在投屏/首帧/源失效” 回调。
- 添加单元测试与模拟仪表脚本（参考 `Tools/test_*.sh`、`Tools/*Smoke.swift`）。

**Android 侧文件结构**

- `StreamProfile.java`：新增 `Transport` 枚举值；必要时新增静态工厂方法配置 `width/height/fps/bitrate/scale/codec/quality`。
- `InstrumentModel`（`InstrumentOutput.kt`）：
  - 新增枚举常量（**枚举名不可改**，用 `settings.putString("model", model.name)` 持久化）；
  - 补充 `matches()` 名称规则、`usesNamedAp`/`supportsAp`/`apGateway`/`usesManualGateway`/`usesThinkerRide`/`usesEasyConnBle` 等能力标记；
  - 如使用 BLE 配网，补 `NinebotVehicleBle`/`EasyConnBleLink`/`ThinkerRideBle` 分支。
- 协议实现：
  - 简单 UDP/TCP 可复用 `MirrorSession` 已有分支；
  - 新协议新增 `XxxConnection.java/kt`（参考 `YunmoConnection`、`ShouquConnection`、`Kove450RRConnection`），在 `MirrorSession.run()` 中按 `profile.transport()` 分派；
  - 若需要秒级 ACK/窗口/暂停语义，实现相应回调并接入 `Listener`。
- `ProjectionService`：
  - 在 `prepareInstrument`/`connectCarLifeSource` 等流程中覆盖新连接方式（P2P/热点/BLE 前置条件）；
  - 检查 `defaultCarLifeResolutionMode`、`resolveCarLifeCanvas`、`InstrumentOutput` 的显示区域是否需要按新仪表适配。
- `DeviceCatalog`/`InstrumentModel.matches`：发现名称校验，避免误连同名设备。
- 添加 JVM 单元测试（`android/app/src/test`）与模拟连接测试；必要时 `androidTest`。

### 5.5 第 3 步：媒体与显示参数

- **源画布**：根据仪表取景/状态栏/圆角/物理像素确定 CarPlay 请求画布（`displayArea`、`viewArea`、`widthPhysicalMM` 图标尺寸）；避免先放大再缩小。
- **协商尺寸**：以仪表上报为准，但必须做安全校验：范围、偶数、纵横比、像素总量；对异常上报回退到已知安全画布。
- **编码**：
  - H.264 Baseline 兼容优先；有证据时再启用 Main/高码率/60 FPS/直传；
  - 码率按像素倍率估算（例如 1024×480 2.5 Mbps，2048×968 约 6 倍），实际以实车 Wi-Fi/解码能力调整；
  - JPEG 限制质量与单帧大小，仅保留最新帧，静态画面可重复/去重。
- **画幅与留白**：`Scale.FIT/CROP/STRETCH`、四边 `OutputDisplayArea`/`DisplayViewArea`，避免仪表状态栏遮挡导航关键内容。
- **音频**：多数两轮仪表只要视频；若某些车型强制要求 `audioEnabled=true` 才能出视频（如 NS125LA），要在该档配置并注释原因。
- **BMS 叠加**：仅对已验证支持合成的仪表启用；否则保持关闭。

### 5.6 第 4 步：连接、发现与安全校验

- **不自动连接扫描到的任意设备**：必须校验 SSID/热点/网关/设备名/MAC/BLE 身份，用户显式选择后保存。
- **命名热点**按正则严格匹配（如 `DIRECT-LA-xxxxxx`、`ZS_`、`NWG150-`、`iteAP`、`ZEEGO-` 等），避免连到同名办公/家庭网络。
- **手动网关/IP**按车型分别保存（Android 的 `usesManualGateway`、`apGateway`；iOS 的 `motorcycleIP-<profile>` 键）。
- **认证与身份**：不得硬编码从样本中抓到的 UUID/公钥/HUID 签名；使用本机生成的 RSA/ECDSA 身份与实时挑战应答；不对抗/绕过原厂授权；不在日志中输出密钥/原始身份载荷。
- **端口冲突**：仪表/原厂 App 常占用固定端口，文档明确“先强退原厂 App/先启动 CarWithin、再开原厂 App”的顺序；错误提示应指出占用与排查，不要吞错。
- **超时与取消**：所有连接/读取/等待都需有界超时；停止时必须唤醒阻塞线程、关闭全部 socket、允许端口复用。

### 5.7 第 5 步：测试与验证门禁

**必须通过的自动化检查**

1. **协议单元测试**：正常报文、边界长度、校验和/CRC、错误字段、截断输入、噪声/额外字节、序列回绕。
2. **模拟仪表联调**：用真实连接类 + 本地模拟仪表（随机端口）覆盖：握手、身份回显、尺寸协商、首帧、持续送帧、心跳、ACK/窗口、取消、停止后端口复用；参考 `Tools/test_shouqu.sh`、`Tools/test_kove450rr*.sh`、`Tools/test_zeeho*.sh`。
3. **回归**：
   - iOS：`swift test`（核心库）+ 旧极核快照校验（`Tools/verify_legacy62.py`）+ 现有输出冒烟脚本；
   - Android：`./gradlew testDebugUnitTest lintDebug assembleDebug`；
   - 新代码不应改变既有档位的默认参数、握手字节或持久化编号。
4. **构建**：
   - iOS：`python3 Tools/generate_project.py` 后 `xcodebuild -project TDSCarKit.xcodeproj -scheme TDSCarKit -configuration Release -sdk iphoneos CODE_SIGNING_ALLOWED=NO ...`（需要含 CarLink 时先构建 Rust 静态库）；
   - Android：Debug/Release 编译通过，注意 R8/资源收缩与 JNI/反射引用。

**必须完成的实车验收矩阵**（不能以模拟替代）

| 项目 | 验收点 |
| --- | --- |
| 连接与引导 | 原厂 App 共存/退出后能按文档顺序出画；热点/P2P/BLE 名称核对 |
| 首帧与持续 | 首次出画；连续导航 10–30 分钟；FPS/延迟/花屏/黑屏 |
| 生命周期 | 锁屏、切后台、回前台、停止/重启、切换输出档位 |
| 断线恢复 | 关闭/重开 Wi-Fi、断连重连、仪表退出后重连、原厂 App 抢占端口 |
| 画面质量 | 文字可读性、纵横比、状态栏遮挡、边距、BMS 卡片（如有） |
| 回传（如有） | 触控、车把按键、音量和拨回行为 |
| 诊断 | 导出日志包含：认证/识别、各端口握手、尺寸协商、首帧/帧计数、断连原因；无敏感密钥 |

只有拿到**该车型/固件**的实车出画与基本稳定性证据后，才把 `isExperimental`/菜单后缀去掉；文档中只把已验证范围写清楚，不扩展到同系所有年款。

### 5.8 第 6 步：收尾交付物

- 菜单/标题/连接说明/中英文文案（iOS `App/Localization/Localizable.xcstrings`、Android `strings.xml` 或代码内 `CWL` 本地化资源）；
- `docs/dashboards/README.md`、`docs/data/vehicles.json` 与 README 车型表（运行 `Tools/sync_vehicle_docs.py` 保持同源）；
- 协议适配记录（抓包摘要、握手字段、验证范围、限制、来源 commit）；
- 贡献者鸣谢与许可证（移植代码保留原作者、SPDX 与 LICENSE；第三方声明更新）；
- 版本号/构建号按发版规则单独调整；
- 诊断日志检查点，方便后续用户反馈定位。

### 5.9 常见错误做法（项目已明确踩过的坑）

1. 只“多写一个品牌名/默认 IP”就宣称适配完成 —— 同协议族也有包名、身份回显、心跳、时间同步、媒体配置差异。
2. 把 TCP 建连成功或握手回包当作出画成功 —— 必须验证首帧、SPS/PPS/IDR 与持续帧。
3. 复用/重排 iOS `HeadUnitOutput` 持久化编号，或重命名 Android 枚举/`MotorcycleProfile` 原始值 —— 会导致升级后用户选错档或丢失地址。
4. 直接修改共享握手/状态机来适配单车型 —— 容易回归已实车验证的旧档位；应通过 Profile 选项/变体隔离。
5. 硬编码抓包中的身份、公钥、签名、网段 —— 安全与合规风险；应使用本机实时身份与可配置地址。
6. iOS 照搬 Android 的 Wi-Fi Direct 方案 —— iOS 无法 P2P 组网，只能加入热点/共网或 BLE 辅助。
7. 忽略原厂 App 端口占用/后台抢焦点 —— 文档明示需强退或按特定先后顺序启动。
8. 把协议模拟通过写成“实车验证” —— 必须先标“实验”，拿到实车反馈后再改状态。

---

## 6. 总结

- **架构**：CarWithin 是“本机会话源 + 统一帧分发 + 多协议输出适配器”的双端原生工程；iOS 强在模拟 CarPlay 主机与多接收端输出，Android 强在复用系统 CarLife 组件与 Wi-Fi Direct/P2P 组网。
- **跨平台**：不是共享运行时，而是同一仓库内两套原生实现 + 同构设计 + 协议代码双向移植；平台差异（CarPlay vs CarLife 宿主、AP vs P2P、后台机制）通过各自实现和文档差异处理。
- **多车机适配**：核心是 Profile + Transport 抽象；连接发现（AP/P2P/mDNS/BLE/二维码/手动 IP）与协议适配器分离；统一处理解码、缩放、编码、封包、关键帧恢复、触控回传和重连；用实验标记、声明式预设、模拟测试和实车验收控制风险。
- **CarPlay / Car+ 调用**：iOS 通过私有 `CoreAccessories` + iAP2 + MFi + RTSP/AirPlay 协议在机内自建无线 CarPlay 主机；Android 通过启动系统车联组件并作为本机 CarLife 车机端连接 127.0.0.1 七端口实现。
- **新车机适配**：先取证分类，优先 `.cwprofile` 或复用现有协议族，确需新协议时按“Protocol/Connection/Output/Profile/注册/测试/实车验收/文档”完整闭环实施，严守持久化 ID、旧档位隔离、真实身份与许可证边界。
