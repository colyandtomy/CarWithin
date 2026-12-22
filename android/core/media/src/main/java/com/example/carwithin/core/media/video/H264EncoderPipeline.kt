package com.example.carwithin.core.media.video

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.os.Bundle
import com.example.carwithin.core.media.codec.Yuv420Writer
import com.example.carwithin.core.protocol.avc.Avc
import com.example.carwithin.core.session.port.EncodedFrame
import com.example.carwithin.core.session.port.EncoderConfig
import com.example.carwithin.core.session.port.EncoderListener
import com.example.carwithin.core.session.port.EncoderPort
import java.io.ByteArrayOutputStream

/**
 * H.264 Baseline encoder pipeline (MediaCodec) extracted from MirrorSession: prefers a GL input
 * Surface upload from Bitmap and falls back to YUV420Flexible input. Handles encoder CSD,
 * partial-frame reassembly and SPS/PPS injection on key frames.
 */
class H264EncoderPipeline(
    private val config: EncoderConfig,
    private val listener: EncoderListener,
) : EncoderPort {
    private var codec: MediaCodec? = null
    private var gpu: GpuEncoderSurface? = null
    private var csd = ByteArray(0)
    private val partial = ByteArrayOutputStream()
    private var partialPts = -1L
    private var partialKey = false
    private var rgb: IntArray? = null
    private var yRow: ByteArray? = null

    override fun start() {
        val format = MediaFormat.createVideoFormat("video/avc", config.width, config.height)
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        format.setInteger(MediaFormat.KEY_BIT_RATE, config.bitrate)
        format.setInteger(MediaFormat.KEY_FRAME_RATE, config.fps)
        format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        format.setInteger(MediaFormat.KEY_PRIORITY, 0)
        format.setInteger(MediaFormat.KEY_LATENCY, 1) // Encoder hint; actual support is device dependent.
        if (Build.VERSION.SDK_INT >= 29) format.setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
        format.setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline)
        format.setInteger(
            MediaFormat.KEY_LEVEL,
            when (config.avcLevel) {
                30 -> MediaCodecInfo.CodecProfileLevel.AVCLevel3
                31 -> MediaCodecInfo.CodecProfileLevel.AVCLevel31
                else -> MediaCodecInfo.CodecProfileLevel.AVCLevel4
            },
        )
        var name = MediaCodecList(MediaCodecList.REGULAR_CODECS).findEncoderForFormat(format)
        var selected: MediaCodec? = null
        var gpuInput: GpuEncoderSurface? = null
        try {
            if (name == null) throw IllegalStateException("没有Surface H.264编码器")
            selected = MediaCodec.createByCodecName(name)
            selected.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            gpuInput = GpuEncoderSurface(selected.createInputSurface(), config.width, config.height)
            selected.start()
            listener.log("输入路径：OpenGL → 编码器Surface（省去CPU RGB→YUV，来源仍为Bitmap）")
        } catch (failure: Exception) {
            gpuInput?.let { runCatching { it.close() } }
            gpuInput = null
            selected?.let { runCatching { it.release() } }
            selected = null
            listener.log("Surface初始化不可用，回退原YUV输入：" + failure.message)
            format.setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
            )
            name = MediaCodecList(MediaCodecList.REGULAR_CODECS).findEncoderForFormat(format)
            if (name == null) throw IllegalStateException("手机没有支持此配置的 H.264 编码器")
            selected = MediaCodec.createByCodecName(name)
            selected.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            selected.start()
        }
        codec = selected
        gpu = gpuInput
        val active = selected
        if (Build.VERSION.SDK_INT >= 29) {
            val info = active.codecInfo
            listener.log(
                "编码器能力：硬件加速=${info.isHardwareAccelerated}，纯软件=${info.isSoftwareOnly}"
            )
        }
        listener.log(
            "编码器 $name，${config.width}×${config.height} Baseline / ${config.fps}fps / " +
                "${config.bitrate / 1000}kbps；约每0.5秒请求关键帧"
        )
        if (gpu == null) {
            rgb = IntArray(config.width * config.height)
            yRow = ByteArray(config.width)
        }
    }

    override fun requestSyncFrame() {
        val codec = codec ?: return
        val params = Bundle()
        params.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
        codec.setParameters(params)
    }

    override fun submit(bitmap: Bitmap, ptsUs: Long, changed: Boolean): Boolean {
        val codec = codec ?: throw IllegalStateException("编码器尚未启动")
        val gpuInput = gpu
        if (gpuInput != null) {
            gpuInput.submit(bitmap, ptsUs, changed)
            return true
        }
        val input = codec.dequeueInputBuffer(0)
        if (input < 0) return false
        val pixels = rgb ?: IntArray(config.width * config.height).also { rgb = it }
        val lumaRow = yRow ?: ByteArray(config.width).also { yRow = it }
        bitmap.getPixels(pixels, 0, config.width, 0, 0, config.width, config.height)
        val image = codec.getInputImage(input)
            ?: throw IllegalStateException("编码器未提供 YUV 输入图像，需适配此手机输入格式")
        try {
            Yuv420Writer.writeYuv(image, pixels, config.width, config.height, lumaRow)
        } finally {
            image.close()
        }
        codec.queueInputBuffer(input, 0, config.width * config.height * 3 / 2, ptsUs, 0)
        return true
    }

    override fun drain(): List<EncodedFrame> {
        val codec = codec ?: return emptyList()
        val frames = ArrayList<EncodedFrame>()
        val info = MediaCodec.BufferInfo()
        while (true) {
            val output = codec.dequeueOutputBuffer(info, 0)
            if (output == MediaCodec.INFO_TRY_AGAIN_LATER) break
            if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val actual = codec.outputFormat
                csd = ByteArray(0)
                for (key in arrayOf("csd-0", "csd-1")) {
                    if (actual.containsKey(key)) {
                        val buffer = actual.getByteBuffer(key) ?: continue
                        csd = Avc.join(csd, Avc.annexB(Avc.bytes(buffer)))
                    }
                }
                listener.log("实际输出 $actual")
                continue
            }
            if (output < 0) continue
            var data: ByteArray
            try {
                val buffer = codec.getOutputBuffer(output)
                if (buffer == null || info.size == 0) continue
                buffer.position(info.offset)
                buffer.limit(info.offset + info.size)
                data = Avc.bytes(buffer)
            } finally {
                codec.releaseOutputBuffer(output, false)
            }
            if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                csd = Avc.annexB(data)
                continue
            }
            var key = (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
            if (partial.size() > 0 && partialPts != info.presentationTimeUs) {
                throw IllegalStateException("编码器分片 PTS 不一致")
            }
            partialPts = info.presentationTimeUs
            partialKey = partialKey || key
            partial.write(data, 0, data.size)
            if ((info.flags and MediaCodec.BUFFER_FLAG_PARTIAL_FRAME) != 0) continue
            data = Avc.annexB(partial.toByteArray())
            partial.reset()
            key = partialKey || Avc.hasNal(data, 5)
            partialKey = false
            if (key && (!Avc.hasNal(data, 7) || !Avc.hasNal(data, 8))) {
                data = Avc.join(csd, data)
            }
            if (key && (!Avc.hasNal(data, 7) || !Avc.hasNal(data, 8))) {
                throw IllegalStateException("关键帧缺少 SPS/PPS")
            }
            frames.add(EncodedFrame(data, key, info.presentationTimeUs))
        }
        return frames
    }

    override fun close() {
        val current = codec
        codec = null
        current?.let { active ->
            runCatching { active.stop() }
            runCatching { active.release() }
        }
        gpu?.let { runCatching { it.close() } }
        gpu = null
    }
}
