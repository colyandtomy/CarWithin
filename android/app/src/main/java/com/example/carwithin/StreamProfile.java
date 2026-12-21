package com.example.carwithin;

/** Output encoding profile. KYMCO H150 reuses the verified NS150GX EasyConn/PXC dialect. */
public record StreamProfile(int width, int height, int fps, int bitrate, int rotation, Scale scale, Codec codec, int jpegQuality, Transport transport) {
    public enum Codec { H264 }
    public enum Scale { FIT, CROP, STRETCH }
    /** NS150GX_TCP: EasyConn/PXC on 10920/10921/10922 with a 10930 wake probe
     *  (package com.sundirohonda.app), RSA-2048 identity, 0x10 media negotiation,
     *  0x70 start and 0x72 frame pulls. */
    public enum Transport { NS150GX_TCP }

    public static StreamProfile kymcoH150() {
        return easyConn(1600, 700, 30, 4000000, Transport.NS150GX_TCP);
    }

    public static StreamProfile easyConn(int width, int height, int fps, int bitrate, Transport variant) {
        return new StreamProfile(width, height, fps, bitrate, 0, Scale.FIT, Codec.H264, 80, variant);
    }

    public boolean easyConn() { return true; }
    public boolean hondaWake() { return transport == Transport.NS150GX_TCP; }

    public String pxcPackage(String fallback) {
        return transport == Transport.NS150GX_TCP ? "com.sundirohonda.app" : fallback;
    }

    public String label() { return "光阳 H150 H.264 / EasyConn"; }

    public boolean requiresLevel4() {
        return avcLevel() >= 40;
    }

    public int avcLevel() {
        return avcLevel(width, height, fps);
    }

    static int avcLevel(int width, int height, int fps) {
        int w = (width + 15) / 16, h = (height + 15) / 16, mb = w * h;
        if (mb <= 1620 && mb * fps <= 40500 && w * w <= 1620 * 8 && h * h <= 1620 * 8) return 30;
        if (mb <= 3600 && mb * fps <= 108000 && w * w <= 3600 * 8 && h * h <= 3600 * 8) return 31;
        return 40;
    }

    public StreamProfile {
        if (codec != Codec.H264) throw new IllegalArgumentException("仅支持 H.264");
        if (transport == null) throw new IllegalArgumentException("需要指定传输方言");
        if (width < 64 || height < 64 || width > 1920 || height > 1920 ||
                (long) width * height > 2073600 || width % 2 != 0 || height % 2 != 0)
            throw new IllegalArgumentException("宽高须为允许范围内的偶数，总像素不超过1920×1080");
        if (fps < 5 || fps > 30 || bitrate < 250000 || bitrate > 8000000 ||
                rotation % 90 != 0 || rotation < 0 || rotation > 270 ||
                scale == null || jpegQuality < 30 || jpegQuality > 95)
            throw new IllegalArgumentException("帧率5–30，码率250–8000kbps，旋转0/90/180/270度");
    }

    /** Output placement in display coordinates, independent of Android so scaling can be tested. */
    public float[] rect(int sourceWidth, int sourceHeight) {
        return rect(sourceWidth, sourceHeight, width, height);
    }

    float[] rect(int sourceWidth, int sourceHeight, int width, int height) {
        if (sourceWidth <= 0 || sourceHeight <= 0) throw new IllegalArgumentException("源尺寸无效");
        int w = rotation % 180 == 0 ? sourceWidth : sourceHeight, h = rotation % 180 == 0 ? sourceHeight : sourceWidth;
        if (scale == Scale.STRETCH) return new float[]{0, 0, width, height};
        float ratio = scale == Scale.FIT ? Math.min((float) width / w, (float) height / h) : Math.max((float) width / w, (float) height / h);
        float rw = w * ratio, rh = h * ratio;
        return new float[]{(width - rw) / 2, (height - rh) / 2, (width + rw) / 2, (height + rh) / 2};
    }
}
