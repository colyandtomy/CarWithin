# 04 输入链路与 CarLife 协议设计

> 范围：本机 CarLife 宿主、`CarLifeLink` 协议栈、输入会话（视频扇出、音频、画布协商、回退/重连）、预览解码。对应旧代码：`vendor/carlife/CarLifeLink.java`、`ProjectionService.kt` 的 `CarLifeSession`/`connectCarLifeSource`/`scheduleCanvas`、`LocalCarLifeHost.kt`、`SurfaceAvcDecoder.kt`、`vendor/media/H264Decoder.java`、`CarLifeAudio.kt`、`BrowserMp4.kt`、`BrowserAvcFeed`。

## 1. 模块与职责边界

| 层/模块 | 组件 | 职责 |
| --- | --- | --- |
| `:core:model` | `HostProfile`/`Hosts`、`InstrumentSpec`、`StreamProfile`、`CanvasMode`、`OutputDisplayArea` | 宿主能力、画布解析输入、配置数据 |
| `:protocol:carlife`（纯 JVM） | `CarLifeLinkClient`、`CarLifeHandshake`、`CarLifeFraming`、`CarLifeMessages`、`CarLifeCrypto`、`CarLifeChannelClient` | 7 通道连接、帧编解码、握手/加密、音视频/触控事件；只通过 `SocketConnector`/`Clock`/`Logger`/`HostTraits` 与外部交互 |
| `:domain` | `SourceState`/`SourceEvent`/`SourceReducer`、`CanvasPlanner`、`CanvasChangePolicy`、`SourceControl` 端口 | 输入会话状态机、画布解析与重协商规则、失败分类 |
| `:platform:media` | `VideoFrameStore`、`SurfaceAvcDecoder`、`BitmapAvcDecoder`、`CarLifeAudioPipeline`、`VideoFrameFanOut`、`BrowserAvcFeed` | 帧归一化与并行扇出、Surface 预览、仪表转码、音频路由与浏览器音频 |
| `:service` | `SourceController`、`CanvasController` | 生命周期驱动：创建/关闭链接、调用媒体管线、定时器/超时/回退/重连、向状态发布事件 |

**禁止**：协议模块引用 Android、Context、SharedPreferences、Log；`SourceController` 不直接操作 MediaCodec/Bitmap；媒体模块不感知车型配置（只接收 `StreamProfile`、`HostTraits`、`OutputDisplayArea` 等纯数据）。

## 2. CarLife 协议栈（从 `CarLifeLink.java` 拆分）

### 2.1 协议事实（实现必须逐字节保持）

- **7 通道**（本端为 CarLife HU 客户端，连接本机 `127.0.0.1`，手机端 Car+ 组件监听）：
  CMD 7240（8 字节头）、VIDEO 8240（12）、MEDIA 9240（12）、TTS 9241（12）、VR 9242（12）、TOUCH 9340（8）、DATA 9440（8）。
- 8 字节头：`u16 length | u16 reserved | u32 messageId`；12 字节头：`u32 length | u32 timestamp | u32 messageId`。
- 消息 ID 与 body 结构全部沿用源码常量（98305 版本、98307 设备信息、98311 视频初始化、98313 视频启动、98343 receiver id、98376 challenge、98378 verified result、98386 features、98411 RSA 公钥、98413 AES ACK；手机→HU 65538/65540/65544/65609/65611/65642/65644/65646；视频 131073；触控 425986/425987/425988）。
- 加密协商后 CMD/TOUCH/VIDEO/MEDIA 的 body 使用 AES/ECB/PKCS5（帧头始终明文）；握手挑战/证明算法、RSA 公钥格式、`expectedProof` 计算、`receiverInfo` 的 `officialDeviceInfo` 字段编号差异均逐行等价移植；不打印密钥/明文敏感数据。
- 音视频事件：`onVideoInit(w,h,fps)`、`onVideoFrame(annexB, timestampSec)`、`onAudioFormat(nav, rate, channels, format)`、`onAudioFrame(nav, data, aac)`、`onAudioStopped(nav, pause)`、`onState`、`onClosed(reason)` 保留语义，但改为密封 `CarLifeEvent` 流向控制器。

### 2.2 模块内拆分

```kotlin
// :protocol:carlife
data class HostTraits(
    val protocolMinor: Int = 0,
    val defersChannels: Boolean = false,
    val officialDeviceInfo: Boolean = false,
    val keepExactCanvas: Boolean = false,
)

data class CarLifeConnectConfig(
    val requestedWidth: Int, val requestedHeight: Int, val requestedFps: Int,
    val host: HostTraits,
    val connectTimeoutMs: Long = 45_000,
)

interface CarLifeLinkClient : AutoCloseable {
    val canvas: Size?                 // 协商后实际画布
    val isClosed: Boolean
    val isVideoStarted: Boolean
    val encryptionOn: Boolean
    fun connect(timeoutMs: Long)      // 挂起/阻塞 I/O 由实现内部调度；可取消
    fun requestKeyframe(): Boolean    // 重发 HU_VIDEO_START
    fun touch(action: Int, x: Int, y: Int): Boolean
    fun stop()
}

interface CarLifeEventSink {
    suspend fun onEvent(event: CarLifeEvent)
}
```

| 组件 | 从旧代码迁移的职责 | 关键约束 |
| --- | --- | --- |
| `CarLifeFraming` | 8/12 字节头读写、`readFully`、长度上限、帧组装 | 保持字节序、校验与异常分类 |
| `CarLifeCrypto` | RSA KeyPair（2048? 沿用旧生成方式）、AES/ECB/PKCS5、挑战 proof、`tryDecrypt` 回退 | 无全局静态 SINK；密钥只在内存，不日志化 |
| `CarLifeMessages` | 所有消息号、payload 构造/解析（版本、deviceInfo、videoInit/start 等） | 与旧 `Proto` 部分逐字节一致 |
| `CarLifeHandshake` | 纯状态机：`CONNECTING→VERSION→CHALLENGE→RSA→AES_ACK→MD_INFO/START_ENCRYPT/ENCRYPT_READY→VIDEO_INIT→VIDEO_START` 及延迟开通道分支 | 输入事件与输出动作可单测；不直接读 socket |
| `CarLifeChannelClient` | 单通道连接/读循环/写锁、代次 `generation`、触控发送队列协程化 | 读写关闭可取消；旧 `generation` 语义保留（过期读循环静默退出） |
| `CarLifeLinkClient` | 组合上述组件；对外暴露 connect/events/touch/requestKeyframe/stop | 移除 `static SINK`；宿主 traits 整对象接收 |

### 2.3 宿主 Traits 的消费（exact canvas 修复）

`CarLifeLinkClient` 初始化时接收 `HostTraits`，而不是多个配置方法：

1. **开通道策略**：`defersChannels=true`（小米）时先只开 CMD 进行版本握手，等收到手机版本/条件满足后再开 VIDEO..DATA；否则（OPPO 基线）先开全部 7 通道。保持旧 `connect()` 的重试预算、`CHANNEL_WAIT_MS=2000` 与 `generation`。
2. **版本**：`protocolMinor` 决定公告的 CarLife 次版本（OPPO 4.0，小米 4.1）。
3. **设备信息**：`officialDeviceInfo=true` 时 `0x18003` 字段编号遵循官方布局。
4. **固定画布**：`keepExactCanvas && requested != 848×480` → 在视频初始化能力字段中设置 `DISABLE_RESOLUTION_OPTION`（等价旧 `preferExactCanvas()`）。OPPO 与百度由 `HostProfile.keepExactCanvas=true` 触发；小米由 `officialDeviceInfo` 隐含路径覆盖；vivo/荣耀不设置。
5. **内容加密询问**：`askContentEncryption` 条件保持 `officialDeviceInfo || keepExactCanvas`（旧行为），不要折成单一字段。
6. `requestKeyframe()`：等价重复发送 `MSG_VIDEO_START`（已视频启动时才发送成功）。
7. 触控：`touch(action, x, y)` 范围钳制 + 入队；触摸线程改为绑定会话作用域的 `Channel`/协程，在关闭时取消；协议坐标裁剪与旧一致。

**测试**：
- 迁移 `CarLifeDeferredChannelTest`（延迟开通道握手顺序）、`StabilityTest`（稳定性/重连/停止）、`LocalCarLifeHostTest`（宿主能力矩阵，含 `keepExactCanvas` 的 OPPO=true、BAIDU=true、XIAOMI=false、VIVO/HONOR=false 且 XIAOMI.officialDeviceInfo=true）。
- 新增 `HostTraitsTest`：断言 `keepExactCanvas` 在请求 1600×700 时置位、在 848×480 时不置位；`officialDeviceInfo` 单独仍触发内容加密；使用 fake `SocketConnector` 验证握手消息序列。

## 3. 输入会话状态机（`SourceState`）

```kotlin
sealed interface SourceState {
    data object Idle : SourceState
    data class Starting(val host: HostProfile?, val sessionId: Long, val requested: Size, val mode: CanvasMode) : SourceState
    data class WaitingForHost(val sessionId: Long, val hostLabelKey: String) : SourceState
    data class Negotiating(val sessionId: Long, val size: Size?, val fps: Int?) : SourceState
    data class Streaming(
        val sessionId: Long, val size: Size, val fps: Int,
        val pictureReady: Boolean, val previewFps: Double? = null, val receiveFps: Double? = null,
    ) : SourceState
    data class Stopping(val sessionId: Long, val reason: StopReason) : SourceState
    data class Failed(val sessionId: Long, val error: CarWithinError) : SourceState
}
```

运行辅助状态（保留旧字段语义，但拆为独立状态切片）：`resolvedCanvas: Size`、`wantedCanvas: Size?`、`rejectedCanvas: Size?`、`hasPicture`、`fallbackPending`、`autoOutput`、`hostSessionStartElapsedMs`。

事件（由 `CarLifeLinkClient`/控制器/定时器产生）：
`HostConnected`、`VideoInit(w,h,fps)`、`FirstKeyframe`、`FrameStats(recvFps, previewFps)`、`Closed(reason)`、`ConnectTimeout`、`FirstFrameTimeout`、`CanvasFallbackRequested`、`SamsungRestart`、`StopRequested`、`CanvasResizeRequested(size)`。

核心迁移规则（必须逐条实现，不得简化）：

1. **启动**：`StartCarLife(withInstrument, canReconnect, host)` 在 `testPattern` 时先停测试输出；重置 `rejectedCanvas/wantedCanvas/lastResize`；`autoOutput = withInstrument && model.isInstrument`；`retryStarterRestart = host == BAIDU_CARLIFE && Build.MANUFACTURER == samsung`（平台信息注入，不在领域判断 Build）；调用 `connectSource(host, retry, target=null, fallback=...)`，若 `autoOutput` 触发 `beginInstrument(canReconnect)`。
2. **画布/帧率选择**（`CanvasPlanner` 纯函数，见 §4）：全高德完整地图或 `CFMOTO_800MTX` → 使用 `resolutionMode` 解析值；仪表 → `instrumentCanvas(profile, displayArea)`；浏览器 → 848×480 或已保存 `browser_preferred_size`；有效 FPS：MTX/500RR 取 `min(state.fps, profile.fps)`，其余 `state.fps`。
3. **连接会话**：创建新 `CarLifeSession`，保存 `previous`（仅在指定 target 时），新会话替换并关闭 `previous`；如果 `previous == null` 立即连接，否则延迟 850ms；记录 `carLifeRunning=true, pictureReady=false, source="等待 {host} 的本机 CarLife 连接"`；连接超时 45s，vivo 60s，在接收线程执行 `connect`。
4. **回退**：百度宿主且非 848×480、非高德完整地图、非 MTX 竖屏默认时，计算 `recoverySize=848×480`；会话 8s 仍无图则 `restoreCanvas()`：若 source 未变、无图、fallback!=null：记录日志、若浏览器模式保存 `browser_preferred_size=fallback`、`rejectedCanvas=requested`、用 fallback 重新连接；**同一 rejected 画布不再回退循环**。
5. **首帧/超时**：`connectTimeout + 5s` 无图则请求关键帧；`connectTimeout + 30s` 无图：有 fallback 则 `restoreCanvas`，否则结束会话并报「等待 CarLife 首帧超时…」；浏览器模式下首帧后若有 resize 目标触发 `scheduleCanvas(size, firstFrame=true)`；若实际画布 != 请求画布，记录宿主调整画布。
6. **视频回调**：`onVideoInit` 校验 `16..3840 × 16..2160`（非法则结束并报「收到不支持的 CarLife 画布」）；记录 `width/height`；`onVideoFrame` 做 Annex-B 归一、`lastPts` 单调、统计、提取 SPS/PPS、首关键帧置 `pictureReady`（并触发「手机已有画面，回到 CarWithin…」提示/自动输出等待条件）、首帧后若有 `wantedCanvas` 触发重协商、扇出给浏览器/解码器/仪表。
7. **Samsung 重启**：`onClosed` 若 `retryStarterRestart && 15s 内 && reason 以「视频通道断开」开头` → 记录日志、停浏览器、关闭当前、以 `retryStarterRestart=false` 重连一次；否则走结束会话/回退判断。
8. **画布重协商**：`scheduleCanvas(size, firstFrame)`：相同 `wantedCanvas` 去重；延迟 `max(1200ms, lastResize + 5000ms - now)`；条件：source 仍为当前、`hasPicture`、`wantedCanvas==size`、`size != rejectedCanvas`、`needsCanvasChange(actual,size)`（宽高比差 >3% 或任一维 >1.25 倍）、`requested != size`；仅 `host==BAIDU_CARLIFE` 真正重连（其他宿主记录「当前车联组件保留原画面，按输出区域等比显示」）；重连前记录 `lastResize`；新会话 `connectSource(host, false, size, actual)`。
9. **结束**：`finishSource(session, message)` 仅在当前 source 匹配时生效；清空 wanted/resize 定时器、停浏览器、`autoOutput=false`、递增 inspection、结束九号车辆导航、connecting 时断开、非测试图时停输出并清理 EasyConn/RC401 AP 路由、关闭会话、更新状态、`releaseForegroundIfIdle()`。
10. **统计与关键帧**：每秒统计 `CarLife WxH · 接收 x FPS / 预览 y FPS`；Surface 解码器需要关键帧且距上次请求 ≥3s 时 `requestKeyframe()`；`pictureReady` 后不再重复提示。

### 3.1 状态与控制器交互

- `SourceController` 在运行时作用域内拥有一个 `activeSession: SourceSession?`，每个 `SourceSession` 带 `SessionId`；所有回调先校验 `sessionId == activeSession.id`，替代旧 `source === this` 闭包守卫与 `main.post`。
- 定时器（850ms 延迟连接、8s 回退、`connectTimeout+5s/30s` 超时、画布节流、850ms 等）用 `Job`/`delay` 挂在会话作用域，cancel 即清理；不使用 `Handler.postDelayed` 裸 Runnable 字段。
- 对外只发领域事件/状态切片；需要启动仪表/浏览器输出通过 `OutputRequest` 回调给 `ProjectionRuntime`（避免 SourceController 直接依赖 OutputController）。

## 4. 画布策略（纯 JVM，可单测）

### 4.1 7 种 `CanvasMode`

旧 `CarLifeResolutionMode` 重命名，标题/说明资源键保持不变：
`INSTRUMENT_PROPORTIONAL`（默认，车机等比高清）、`INSTRUMENT_SMOOTH`（车机等比流畅，MTX 默认）、`PHONE_PROPORTIONAL`（手机等比横屏）、`HD_1080`（1920×1080）、`HD_900`（1600×900）、`HD_720`（1280×720）、`SD_480`（848×480）。

`defaultCanvasMode(id)`：`CFMOTO_800MTX → INSTRUMENT_SMOOTH`，其余默认 `INSTRUMENT_PROPORTIONAL`。

### 4.2 算法（逐行等价）

```kotlin
object CanvasPlanner {
    fun proportionalCanvasSize(
        sourceWidth: Int, sourceHeight: Int, forceLandscape: Boolean,
        maxLong: Int = 1920, maxShort: Int = 1080,
    ): Pair<Int, Int> {
        val rawW = sourceWidth.coerceAtLeast(1)
        val rawH = sourceHeight.coerceAtLeast(1)
        val (w, h) = if (forceLandscape && rawH > rawW) rawH to rawW else rawW to rawH
        val landscape = w >= h
        val limitW = if (landscape) maxLong else maxShort
        val limitH = if (landscape) maxShort else maxLong
        val scale = minOf(limitW.toDouble() / w, limitH.toDouble() / h)
        fun align8(value: Double, limit: Int): Int {
            val rounded = ((value / 8.0) + 0.5).toInt() * 8
            return rounded.coerceIn(320, limit and -8)
        }
        return align8(w * scale, limitW) to align8(h * scale, limitH)
    }

    fun resolve(mode: CanvasMode, spec: InstrumentSpec, phoneW: Int, phoneH: Int): Pair<Int, Int> = when (mode) {
        CanvasMode.PHONE_PROPORTIONAL -> proportionalCanvasSize(phoneW, phoneH, true)
        CanvasMode.INSTRUMENT_SMOOTH -> spec.profile?.let { p ->
            val maxLong = maxOf(1104, maxOf(p.width, p.height)).coerceAtMost(1920)
            val maxShort = maxOf(720, minOf(p.width, p.height)).coerceAtMost(1080)
            proportionalCanvasSize(p.width, p.height, false, maxLong, maxShort)
        } ?: proportionalCanvasSize(phoneW, phoneH, true, 1280, 720)
        CanvasMode.INSTRUMENT_PROPORTIONAL -> spec.profile?.let {
            proportionalCanvasSize(it.width, it.height, false)
        } ?: proportionalCanvasSize(phoneW, phoneH, true)
        CanvasMode.HD_1080 -> 1920 to 1080
        CanvasMode.HD_900 -> 1600 to 900
        CanvasMode.HD_720 -> 1280 to 720
        CanvasMode.SD_480 -> 848 to 480
    }

    fun browserCanvasSize(width: Int, height: Int): Pair<Int, Int>? { /* 320..8192 → 缩至 ≤1920×1080 并偶数 */ }

    fun instrumentCanvas(profile: StreamProfile, area: OutputDisplayArea, w: Int = profile.width, h: Int = profile.height): Pair<Int, Int> {
        // 旧 AdaptiveCanvas.kt：扣除四边显示区；scale=min(1920/max, 1080/min, max(1,320/min))；偶数对齐；
        // min <320 回退 848×480；rotation%180 !=0 时交换 x/y 以补偿旋转
    }

    fun needsCanvasChange(current: Pair<Int,Int>, wanted: Pair<Int,Int>): Boolean {
        val (w,h)=current; val (x,y)=wanted
        val aspect = abs(w*y - h*x) > max(w*y, h*x) * 0.03
        return aspect || x > w*1.25 || y > h*1.25
    }
}
```

- `OutputDisplayArea` 保持 4 边值、`encode/decode` 字符串兼容、`bounded(width,height)` 最小保留尺寸 64；`KOVE_800X_HARD` 无保存时默认 `bottom=30`。
- `BrowserScreenOwner.accepts(id, now)`：12s 内仅一个主窗口；`recordBrowserScreen` 记录 `browser_screen_<id>`（最多 20 条）、更新 `browser_preferred_size`；尺寸变化通过 `CanvasChangePolicy` 触发 `scheduleCanvas`，但被 `rejectedCanvas` 拒绝的尺寸不再循环。
- 平台提供 `PhoneScreenSizeProvider`（`WindowManager.maximumWindowMetrics` API 30+ / `DisplayMetrics` 兜底）注入领域策略；策略本身纯 JVM。

## 5. 视频帧扇出与解码管线（`:platform:media`）

### 5.1 旧实现问题与新结构

旧 `CarLifeSession.onVideoFrame` 为 `@Synchronized`，在锁内调用 `surfaceDecoder.feed` 与 `feedInstrument`（包含 `dequeueInputBuffer(10_000)`），且 `VideoPreview` 一把锁兼管预览、浏览器 JPEG 缓存、仪表绘制。新架构：

1. 协议线程只产出不可变 `EncodedVideoFrame(bytes, ptsUs, key, sps?, pps?)`，按会话作用域提交到 `VideoFrameBus`（`MutableSharedFlow(extraBufferCapacity=…, onBufferOverflow=DROP_OLDEST)` 或单消费者 Channel，禁止在协议读线程做解码阻塞）。
2. `VideoFrameBus` 由一个专用消费者协程（`Dispatchers.Default.limitedParallelism(1)`，会话作用域）顺序扇出到多个 sink：
   - `SurfaceFrameSink`：仅当预览 Surface 已 attach；调用 `SurfaceAvcDecoder.offer(...)`；输出渲染帧数与丢帧；缺关键帧标记，由 `SourceController` 3000ms 节流请求关键帧。
   - `InstrumentFrameSink`：仅当 `instrumentEnabled`（有仪表输出或浏览器 JPEG 回退）；内部 `BitmapAvcDecoder` 异步产 Bitmap；首帧等关键帧 + 拼接 SPS/PPS；输出给 `VideoFrameStore.update(bitmap)`。
   - `BrowserFrameSink`：`BrowserAvcFeed.offer(...)`（fMP4 初始化+分片，按 viewer 队列）。
   - `Audio` 不在此总线，由链接音频事件独立协程处理。
3. 各 sink 内部状态独立、各自加锁/无锁批量，不使用跨预览/浏览器/仪表的共享大锁；若某 sink 阻塞/关闭，不影响其余（失败只禁用该 sink 并记录）。
4. 内存：`VideoFrameStore` 持有当前 ARGB_8888 预览帧（来源解码器拥有输入 Bitmap，拷贝一次）；`PreviewFrameRenderer`/`InstrumentFrameRenderer`/`BrowserJpegEncoder` 只读快照并管理自身目标 Bitmap，`clear()` 时释放；避免旧 `Bitmap.recycle` 竞争，用不可变 `FrameSnapshot(bitmap, serial, generation)` 并在消费端引用计数或拷贝。

### 5.2 预览与仪表

- `SurfaceAvcDecoder`：保留 attach/detach、MediaCodec 配置、表面尺寸变化重建、首帧/关键帧等待、`framesRendered` 原子计数、`needsKeyFrame`、`closeCodec` 语义；改为非阻塞 `feed` 或由媒体 lane 串行调用；回调切回 `Dispatchers.Main.immediate` 仅更新 UI 统计，不直接在 codec 线程改状态。
- `BitmapAvcDecoder`（原 `H264Decoder`）：构造参数 `(listener, width, height, displayFps)`；输入 Annex-B；输出 Bitmap 给 `VideoFrameStore`；保留限制（队列深度、等待关键帧、释放/错误回调）；解码不在主线程。
- `VideoFrameStore` 提供：
  - `update(bitmap)`：尺寸相同复用目标 Bitmap，否则重建；`serial++`；通知帧观察者。
  - `clear()`：释放 bitmap、`serial++`、`previewGeneration++`、清缓存。
  - `snapshotDescriptor(): FrameDescriptor(serial, generation, width, height)` 等非阻塞读取，供预览/编码/浏览器按需绘制。
- `InstrumentFrameRenderer.render(canvas, paint, frame)`：保留 `VideoPreview.source` 的绘制算法：`profile.rect(...)` 适配有效显示区（扣除 `OutputDisplayArea`）、黑底、clip、`BatteryCardFrame` 叠加；仅当 serial 变化时重绘；记录 `fresh`、`updates`、`drawn` 与 `submitted()` 供 FramePacing；`observeFrames` 改为帧更新回调/`Channel`，供 JPEG 会话唤醒。
- `BrowserJpegEncoder`：独立锁 + 独立缩放 Bitmap，最长边 960 不放大，质量 70；按 `(serial, previewGeneration)` 缓存最近 JPEG；避免旧跨类共享锁。

### 5.3 音频管线

`CarLifeAudioPipeline`（替代 `CarLifeSession` 内双 `CarLifeAudio` 构造）：

- 两路：`media`（`navigation=false`，可带 `BrowserAudioFeed`）与 `navigation`（`navigation=true`）。
- 每路状态：`configure(sampleRate, channels, format)`、`accept(bytes, aac)`、`pause()`、`reset()`、`endPrompt()`、`close()`；AAC 用 MediaCodec 解码为 PCM，裸 PCM 直接输出；`PhoneAudioOutput`（AudioTrack + 预缓冲 + 独立播放线程改为协程/音频线程 + 队列）保留预缓冲 `max(1, bytesPerSecond*150/1000)` 与路由切换语义。
- 宿主策略（从旧 `CarLifeSession` 抽出 `AudioRoutingPolicy(host)`）：
  - Xiaomi：`excludeFromCapture=true`；媒体 `phoneUsage=USAGE_ASSISTANCE_NAVIGATION_GUIDANCE`；导航默认 `USAGE_ASSISTANCE_NAVIGATION_GUIDANCE`。
  - OPPO/vivo：`physicalOutput = carWithPhysicalOutput()`（外部蓝牙/耳机/USB 优先，单一则用该设备，多个遵循系统路由，否则内置扬声器）；`excludeFromCapture=true`；媒体 `USAGE_MEDIA`。
  - 其他宿主：默认手机输出（蓝牙 A2DP 随系统），`USAGE_MEDIA`。
  - 注册 `AudioDeviceCallback` 在设备增删时 `refreshRoute()`；关闭时注销。
- 浏览器伴音：仅 BROWSER 档且 `browserSound=true` 时创建 `BrowserAudioFeed`，`CarLifeAudioPipeline` 媒体路把 PCM 写入队列（最多 12 块，供 `/token/audio`），导航仍走手机输出；`selectSound` 仅 CarLife 未运行时可改，下次启动生效；切换时释放旧 feed。
- 状态回调：`onAudioStopped(navigation, pause)`：`pause → audio.pause()`；导航结束 → `endPrompt()`；媒体结束 → `reset()`。

## 6. 音视频回调与状态发布

- 协议事件 → `CarLifeEventSink`（在会话作用域）→ `SourceController` 归并：
  - `onState(text)`：转为 `SourceStatusMessage`（保留原始协议日志文本供日志，不参与逻辑判断）；UI 展示需要本地化时用 `SourcePhase` + 关键参数映射资源。
  - `onVideoInit`：更新 size/fps 并进入 `Negotiating/Streaming`。
  - `onVideoFrame`：归一化/扇出与首关键帧判定由控制器/媒体总线完成。
  - `onClosed(reason)`：分类为 `ClosedReason`（`VideoChannelClosed`、`Stopped`、`HostExited`、`ProtocolError`）；旧代码用 `reason.startsWith("视频通道断开")` 判断三星重启，新实现应以 `CarLifeClosedReason` 分类字段（同时在日志保留原文），**不得**用中文前缀做逻辑判断。`CarLifeLinkClient` 在关闭原因处标注分类（协议层可定义 `CloseCause`：NormalStop、VideoChannelLost、SocketError、HandshakeFailed、PeerClosed 等）。
- 日志：保留原有关键日志内容（连接阶段、画布协商、关键帧、首帧、统计、回退、重连），但经结构化 `LogEvent(module="CarLife", level, message, fields)`；旧日志解析/诊断页显示格式 `HH:mm:ss.SSS message` 保持一致。

## 7. 关闭顺序与资源释放

会话关闭（`SourceController.stop(sessionId, reason)`）：

1. 取消会话作用域（取消所有定时器/等待/连接/音频协程）。
2. `CarLifeLinkClient.stop()` → 关闭 7 通道 socket（幂等，触发读循环按 generation 静默退出）。
3. 取消音频协程、释放两路 `CarLifeAudioPipeline`、注销 `AudioDeviceCallback`。
4. 关闭 `SurfaceAvcDecoder` codec（保留 Surface 对象，detach 由 UI 生命周期负责）、释放 `BitmapAvcDecoder`、`VideoFrameStore.clear()`。
5. 停止浏览器（由 `BrowserOutputController` 监听 source 结束事件触发）与仪表输出（`OutputController`）；若为测试图则保留输出。
6. 结束九号车辆导航、清理 EasyConn BLE / RC401 AP 路由（仅需断开时）。
7. 发布 `SourceState.Idle/Stopped`，更新前台服务生命周期 `releaseForegroundIfIdle()`。
8. 所有关闭操作需在超时（如 2s）内完成并记录耗时；重复关闭幂等。

## 8. 失败分类与错误码（示例）

```kotlin
sealed interface SourceError : CarWithinError {
    data object HostNotInstalled : SourceError
    data object ConnectTimeout : SourceError
    data class UnsupportedCanvas(val w: Int, val h: Int) : SourceError
    data object FirstFrameTimeout : SourceError
    data class VideoFormat(val cause: String) : SourceError
    data class Transport(val cause: String) : SourceError
    data class Protocol(val step: String, val cause: String) : SourceError
}
```

UI 映射：
- `ConnectTimeout` → 「等待 CarLife 首帧超时，请检查 {host} 版本和连接界面」（旧结束文案）或连接阶段对应提示；
- `UnsupportedCanvas` → 「收到不支持的 CarLife 画布 w×h」；
- `VideoFormat` → 「CarLife 视频格式异常 · cause」；
- 其余保留旧中文语义但通过资源 + 参数生成。

## 9. 验收用例（摘）

1. OPPO/Baidu/小米/vivo/荣耀分别启动：协议消息序列、开通道时机、协议次版本、设备信息格式、是否发送 `DISABLE_RESOLUTION_OPTION`（OPPO 1600×700 → 发送；848×480 → 不发送；小米由官方设备信息路径覆盖）与旧实现一致。
2. 百度宿主请求 1024×600 无首帧：8s 后回退 848×480 并仅回退一次；app 显示/日志/偏好更新正确。
3. 三星 + 百度 15s 内 `VideoChannelLost` 重连一次；其他宿主/超时/手动停止不重连。
4. 多消费者：预览、仪表转码、浏览器 fMP4、音频同时开启时丢帧/错误互不影响；主线程无解码/锁阻塞。
5. 画布重协商：仅百度宿主在几何变化满足阈值时重连，节流 1.2s/5s，3% 宽高比/1.25 倍阈值、拒绝画布不循环。
6. 浏览器尺寸跟踪：最多 20 条记录、12s 内单主窗口、`/token/screen` 校验、`browser_preferred_size` 生效。
7. 音频路由：小米导航 usage/排除回采；OPPO/vivo 物理输出切换刷新；浏览器伴音入队且导航仍走手机；`onAudioStopped` 三种语义。
8. 关闭：任何状态在 2s 内确定性释放 socket/codec/音频/线程；快速启动-停止-再启动无旧回调污染（SessionId 守卫）。
