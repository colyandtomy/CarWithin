package com.example.carwithin;

import android.graphics.*;
import android.media.*;
import android.os.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.concurrent.locks.LockSupport;

/** Encodes the CarLife preview bitmap and sends H.264 frames over the KYMCO EasyConn session. */
public final class MirrorSession {
    public interface Listener {
        void log(String message);
        void stats(String message);
        default void geometry(int width, int height) {}
        void finished();
        default void finished(String reason) { finished(); }
        default void acknowledged(long elapsed) {}
        default void transportLost(String reason) { finished(reason); }
    }
    public interface FrameSource {
        boolean draw(Canvas canvas, Paint paint, int frame);
        default long freshFrames() { return -1; }
        default long captureStartedNs() { return 0; }
        default long readyNs() { return 0; }
        default boolean freshFrame() { return true; }
        default boolean hasFreshFrame() { return true; }
        default void submitted() {}
        default long maxReadyGapNs() { return 0; }
        default boolean observeFrames(Runnable listener) { return false; }
        default void close() {}
    }
    private final android.content.Context context;
    private final P2pController.Route route;
    private final Listener listener;
    private final StreamProfile profile;
    private final FrameSource source;
    private volatile boolean stopped;
    private volatile TailingConnection tailing;

    public MirrorSession(android.content.Context context, P2pController.Route route,
                         StreamProfile profile, FrameSource source, Listener listener) {
        this.context = context.getApplicationContext();
        this.route = route;
        this.profile = profile;
        this.listener = listener;
        this.source = source != null ? source : (canvas, paint, frame) -> {
            canvas.save();
            canvas.scale(canvas.getWidth() / 848f, canvas.getHeight() / 480f);
            TestPattern.draw(canvas, paint, frame, profile.fps());
            canvas.restore();
            return true;
        };
    }

    public void stop() {
        stopped = true;
        TailingConnection connection = tailing;
        if (connection != null) connection.cancelVideoRead();
    }

    public void run() {
        if (stopped) return;
        if (route == null) {
            listener.log("会话失败：缺少仪表路由");
            source.close();
            listener.finished();
            return;
        }
        TailingConnection pxc = new TailingConnection(context, route, profile, listener);
        tailing = pxc;
        MediaCodec codec = null;
        GpuEncoderSurface gpu = null;
        Bitmap bitmap = null;
        long[] packets = {0}, bytes = {0};
        int frames = 0;
        try {
            if (stopped) return;
            int width = profile.width(), height = profile.height(), fps = profile.fps(), bitrate = profile.bitrate();
            pxc.start();
            width = pxc.mediaWidth();
            height = pxc.mediaHeight();
            listener.stats("EasyConn 仪表已协商 " + width + "×" + height + "，等待画面");
            listener.geometry(width, height);
            MediaFormat format = MediaFormat.createVideoFormat("video/avc", width, height);
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            format.setInteger(MediaFormat.KEY_BIT_RATE, bitrate);
            format.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
            format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
            format.setInteger(MediaFormat.KEY_PRIORITY, 0);
            format.setInteger(MediaFormat.KEY_LATENCY, 1); // Encoder hint; actual support is device dependent.
            if (Build.VERSION.SDK_INT >= 29) format.setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0);
            format.setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline);
            int level = StreamProfile.avcLevel(width, height, fps);
            format.setInteger(MediaFormat.KEY_LEVEL, level == 30 ? MediaCodecInfo.CodecProfileLevel.AVCLevel3
                : level == 31 ? MediaCodecInfo.CodecProfileLevel.AVCLevel31 : MediaCodecInfo.CodecProfileLevel.AVCLevel4);
            String name = new MediaCodecList(MediaCodecList.REGULAR_CODECS).findEncoderForFormat(format);
            try {
                if (name == null) throw new IllegalStateException("没有Surface H.264编码器");
                codec = MediaCodec.createByCodecName(name);
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
                gpu = new GpuEncoderSurface(codec.createInputSurface(), width, height);
                codec.start();
                listener.log("输入路径：OpenGL → 编码器Surface（省去CPU RGB→YUV，来源仍为Bitmap）");
            } catch (Exception e) {
                if (gpu != null) { gpu.close(); gpu = null; }
                if (codec != null) { codec.release(); codec = null; }
                listener.log("Surface初始化不可用，回退原YUV输入：" + e.getMessage());
                format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
                name = new MediaCodecList(MediaCodecList.REGULAR_CODECS).findEncoderForFormat(format);
                if (name == null) throw new IllegalStateException("手机没有支持此配置的 H.264 编码器");
                codec = MediaCodec.createByCodecName(name);
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
                codec.start();
            }
            if (Build.VERSION.SDK_INT >= 29)
                listener.log("编码器能力：硬件加速=" + codec.getCodecInfo().isHardwareAccelerated() + "，纯软件=" + codec.getCodecInfo().isSoftwareOnly());
            listener.log("编码器 " + name + "，" + width + "×" + height + " Baseline / " + fps + "fps / " + bitrate / 1000 + "kbps；约每0.5秒请求关键帧");
            bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            int[] rgb = gpu == null ? new int[width * height] : null;
            byte[] yRow = gpu == null ? new byte[width] : null;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            byte[] csd = new byte[0];
            ByteArrayOutputStream partial = new ByteArrayOutputStream();
            long partialPts = -1;
            boolean partialKey = false;
            int submitted = 0;
            long began = SystemClock.elapsedRealtime(), nextFrame = began, nextSync = began + 500, nextStats = began + 1000, firstPts = -1, lastSubmittedAt = -1;
            long lastStatsAt = began, lastSourceFrames = 0, lastEncodedFrames = 0, sourceFrames = 0;
            record Pending(long captured, long ready, long drawStarted, long queued, boolean fresh) {}
            Map<Long, Pending> inFlight = new HashMap<>();
            long conversionNs = 0, conversionCount = 0, codecNs = 0, codecCount = 0;
            long sourceNs = 0, busNs = 0, phoneNs = 0, phoneMaxNs = 0, freshCount = 0, sendNs = 0, sendMaxNs = 0, sendCount = 0;
            long inputMaxNs = 0, lastOutputNs = 0, outputGapMaxNs = 0;
            int keyCount = 0, maxFrameBytes = 0;
            while (!stopped) {
                long now = SystemClock.elapsedRealtime();
                if (inFlight.size() < 2 && FramePacing.shouldSubmit(now, nextFrame, lastSubmittedAt, source.hasFreshFrame(), fps)) {
                    if (now >= nextSync) {
                        Bundle b = new Bundle();
                        b.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0);
                        codec.setParameters(b);
                        nextSync = now + 500;
                    }
                    long drawStartedNs = SystemClock.elapsedRealtimeNanos();
                    int input = source.draw(canvas, paint, submitted) ? (gpu != null ? 0 : codec.dequeueInputBuffer(0)) : -1;
                    if (input >= 0) {
                        long pts = (now - began) * 1000;
                        if (gpu != null) gpu.submit(bitmap, pts, source.freshFrame());
                        else {
                            bitmap.getPixels(rgb, 0, width, 0, 0, width, height);
                            Image image = codec.getInputImage(input);
                            if (image == null) throw new IllegalStateException("编码器未提供 YUV 输入图像，需适配此手机输入格式");
                            try { writeYuv(image, rgb, width, height, yRow); } finally { image.close(); }
                            codec.queueInputBuffer(input, 0, width * height * 3 / 2, pts, 0);
                        }
                        long queuedNs = SystemClock.elapsedRealtimeNanos();
                        conversionNs += queuedNs - drawStartedNs;
                        conversionCount++;
                        inputMaxNs = Math.max(inputMaxNs, queuedNs - drawStartedNs);
                        long captured = source.captureStartedNs(), ready = source.readyNs();
                        inFlight.put(pts, new Pending(captured > 0 ? captured : drawStartedNs, ready > 0 ? ready : drawStartedNs, drawStartedNs, queuedNs, source.freshFrame()));
                        submitted++;
                        source.submitted();
                        lastSubmittedAt = now;
                        nextFrame = FramePacing.nextDeadline(now, nextFrame, fps);
                    }
                }
                int output;
                while ((output = codec.dequeueOutputBuffer(info, 0)) != MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        MediaFormat actual = codec.getOutputFormat();
                        csd = new byte[0];
                        for (String k : new String[]{"csd-0", "csd-1"})
                            if (actual.containsKey(k)) csd = Avc.join(csd, Avc.annexB(Avc.bytes(actual.getByteBuffer(k))));
                        listener.log("实际输出 " + actual);
                        continue;
                    }
                    if (output < 0) continue;
                    byte[] data;
                    try {
                        ByteBuffer b = codec.getOutputBuffer(output);
                        if (b == null || info.size == 0) continue;
                        b.position(info.offset);
                        b.limit(info.offset + info.size);
                        data = Avc.bytes(b);
                    } finally {
                        codec.releaseOutputBuffer(output, false);
                    }
                    if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) { csd = Avc.annexB(data); continue; }
                    boolean key = (info.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0;
                    if (partial.size() > 0 && partialPts != info.presentationTimeUs) throw new IllegalStateException("编码器分片 PTS 不一致");
                    partialPts = info.presentationTimeUs;
                    partialKey |= key;
                    partial.write(data, 0, data.length);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_PARTIAL_FRAME) != 0) continue;
                    Pending pending = inFlight.remove(info.presentationTimeUs);
                    if (pending != null) { codecNs += SystemClock.elapsedRealtimeNanos() - pending.queued(); codecCount++; }
                    data = Avc.annexB(partial.toByteArray());
                    partial.reset();
                    key = partialKey || Avc.hasNal(data, 5);
                    partialKey = false;
                    if (key && (!Avc.hasNal(data, 7) || !Avc.hasNal(data, 8))) data = Avc.join(csd, data);
                    if (key && (!Avc.hasNal(data, 7) || !Avc.hasNal(data, 8))) throw new IllegalStateException("关键帧缺少 SPS/PPS");
                    if (firstPts < 0) firstPts = info.presentationTimeUs;
                    long timestamp = Math.max(0, (info.presentationTimeUs - firstPts) / 1000);
                    long sendStartedNs = SystemClock.elapsedRealtimeNanos();
                    pxc.sendAvc(data);
                    packets[0]++;
                    bytes[0] += data.length;
                    frames++;
                    long sentNs = SystemClock.elapsedRealtimeNanos(), sendElapsed = sentNs - sendStartedNs;
                    if (lastOutputNs > 0) outputGapMaxNs = Math.max(outputGapMaxNs, sentNs - lastOutputNs);
                    lastOutputNs = sentNs;
                    maxFrameBytes = Math.max(maxFrameBytes, data.length);
                    if (key) keyCount++;
                    sendNs += sendElapsed;
                    sendMaxNs = Math.max(sendMaxNs, sendElapsed);
                    sendCount++;
                    if (pending != null && pending.fresh()) {
                        sourceNs += Math.max(0, pending.ready() - pending.captured());
                        busNs += Math.max(0, pending.drawStarted() - pending.ready());
                        long age = Math.max(0, sentNs - pending.captured());
                        phoneNs += age;
                        phoneMaxNs = Math.max(phoneMaxNs, age);
                        freshCount++;
                    }
                }
                now = SystemClock.elapsedRealtime();
                long fresh = source.freshFrames();
                sourceFrames = Math.max(sourceFrames, fresh < 0 ? submitted : fresh);
                if (now >= nextStats) {
                    long elapsed = Math.max(1, now - lastStatsAt);
                    String rates = String.format(Locale.US, "来源 %.1f FPS · 编码 %.1f FPS",
                        (sourceFrames - lastSourceFrames) * 1000.0 / elapsed, (frames - lastEncodedFrames) * 1000.0 / elapsed);
                    listener.stats("发送中 · " + rates + "\n累计编码 " + frames + " 帧 · TCP " + packets[0] + " 包 / " + bytes[0] / 1024 + " KiB\n" +
                        "仪表已请求 " + packets[0] + " 帧");
                    listener.log("FPS：" + rates + "，目标 " + fps + " FPS");
                    listener.log(String.format(Locale.US, "手机耗时：画面合成+输入准备 %.1f ms/帧，编码提交至输出 %.1f ms/帧，待编码 %d 帧（非端到端延迟）",
                        conversionNs / 1e6 / Math.max(1, conversionCount), codecNs / 1e6 / Math.max(1, codecCount), inFlight.size()));
                    if (freshCount > 0) listener.log(String.format(Locale.US, "新来源帧：采集转换 %.1f ms，等候编码 %.1f ms，处理开始至发送返回 %.1f / 最大 %.1f ms（%d帧；不含仪表显示/空口排队）",
                        sourceNs / 1e6 / freshCount, busNs / 1e6 / freshCount, phoneNs / 1e6 / freshCount, phoneMaxNs / 1e6, freshCount));
                    listener.log(String.format(Locale.US, "封包/发送：平均 %.1f / 最大 %.1f ms/帧", sendNs / 1e6 / Math.max(1, sendCount), sendMaxNs / 1e6));
                    listener.log(String.format(Locale.US, "节奏：来源最大间隔 %.1f ms，输出最大间隔 %.1f ms，输入最长 %.1f ms，最大压缩帧 %.1f KiB，关键帧 %d（静止补帧间隔会变长）",
                        source.maxReadyGapNs() / 1e6, outputGapMaxNs / 1e6, inputMaxNs / 1e6, maxFrameBytes / 1024.0, keyCount));
                    inputMaxNs = 0; outputGapMaxNs = 0; keyCount = 0; maxFrameBytes = 0;
                    sourceNs = 0; busNs = 0; phoneNs = 0; phoneMaxNs = 0; freshCount = 0; sendNs = 0; sendMaxNs = 0; sendCount = 0;
                    conversionNs = 0; conversionCount = 0; codecNs = 0; codecCount = 0;
                    lastStatsAt = now;
                    lastSourceFrames = sourceFrames;
                    lastEncodedFrames = frames;
                    nextStats = now + 1000;
                }
                LockSupport.parkNanos(1000000);
            }
            listener.log("发送结束：来源更新 " + sourceFrames + " 帧，编码 " + frames + " 帧，封包 " + packets[0] + " 个（TCP）");
        } catch (Exception e) {
            if (!stopped) listener.log("会话失败：" + e.getClass().getSimpleName() + " / " + e.getMessage());
        } finally {
            if (pxc != null) { pxc.close(); tailing = null; }
            if (codec != null) { try { codec.stop(); } catch (Exception ignored) {} codec.release(); }
            if (gpu != null) gpu.close();
            if (bitmap != null) bitmap.recycle();
            source.close();
            listener.finished();
        }
    }

    private static void writeYuv(Image image, int[] rgb, int width, int height, byte[] yRow) {
        Image.Plane[] planes = image.getPlanes();
        if (planes.length != 3) throw new IllegalStateException("不是三平面 YUV420 图像");
        ByteBuffer y = planes[0].getBuffer(), u = planes[1].getBuffer(), v = planes[2].getBuffer();
        int y0 = y.position(), u0 = u.position(), v0 = v.position();
        int ys = planes[0].getRowStride(), yp = planes[0].getPixelStride();
        int us = planes[1].getRowStride(), up = planes[1].getPixelStride();
        int vs = planes[2].getRowStride(), vp = planes[2].getPixelStride();
        for (int row = 0; row < height; row++) {
            for (int col = 0; col < width; col++) {
                int color = rgb[row * width + col], r = (color >> 16) & 255, g = (color >> 8) & 255, b = color & 255;
                byte luma = (byte) clamp(((66 * r + 129 * g + 25 * b + 128) >> 8) + 16);
                if (yp == 1) yRow[col] = luma; else y.put(y0 + row * ys + col * yp, luma);
                if ((row & 1) == 0 && (col & 1) == 0) {
                    int ar = 0, ag = 0, ab = 0;
                    for (int dy = 0; dy < 2; dy++) for (int dx = 0; dx < 2; dx++) {
                        int p = rgb[(row + dy) * width + col + dx];
                        ar += (p >> 16) & 255; ag += (p >> 8) & 255; ab += p & 255;
                    }
                    ar /= 4; ag /= 4; ab /= 4;
                    u.put(u0 + (row / 2) * us + (col / 2) * up, (byte) clamp(((-38 * ar - 74 * ag + 112 * ab + 128) >> 8) + 128));
                    v.put(v0 + (row / 2) * vs + (col / 2) * vp, (byte) clamp(((112 * ar - 94 * ag - 18 * ab + 128) >> 8) + 128));
                }
            }
            if (yp == 1) { y.position(y0 + row * ys); y.put(yRow, 0, width); }
        }
    }

    private static int clamp(int n) { return Math.max(0, Math.min(255, n)); }
}
