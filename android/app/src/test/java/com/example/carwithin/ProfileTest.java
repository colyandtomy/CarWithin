package com.example.carwithin;
import org.junit.Test;
import static org.junit.Assert.*;

public class ProfileTest {
    @Test public void kymcoProfileIsValidatedAndMatchesEasyConn() {
        StreamProfile p = StreamProfile.kymcoH150();
        assertEquals(1600, p.width());
        assertEquals(700, p.height());
        assertEquals(30, p.fps());
        assertEquals(4000000, p.bitrate());
        assertEquals(StreamProfile.Scale.FIT, p.scale());
        assertEquals(StreamProfile.Codec.H264, p.codec());
        assertEquals(StreamProfile.Transport.NS150GX_TCP, p.transport());
        assertTrue(p.easyConn());
        assertTrue(p.hondaWake());
        assertEquals("com.sundirohonda.app", p.pxcPackage("fallback"));
        assertEquals("光阳 H150 H.264 / EasyConn", p.label());
        assertEquals(40, p.avcLevel());
        assertTrue(p.requiresLevel4());
    }

    @Test public void h264LevelAccountsForFrameRateAndMacroblockPadding() {
        assertEquals(30, StreamProfile.avcLevel(848, 480, 20));
        assertEquals(31, StreamProfile.avcLevel(848, 480, 30));
        assertEquals(30, StreamProfile.avcLevel(800, 368, 30));
        assertEquals(40, StreamProfile.avcLevel(1920, 1080, 20));
    }

    @Test public void profileDefaultsToFitAndH264() {
        StreamProfile p = StreamProfile.easyConn(1024, 600, 25, 2000000, StreamProfile.Transport.NS150GX_TCP);
        assertEquals(StreamProfile.Scale.FIT, p.scale());
        assertEquals(StreamProfile.Codec.H264, p.codec());
        assertEquals(80, p.jpegQuality());
        assertEquals(0, p.rotation());
    }

    @Test public void portraitFitsWithoutStretching() {
        StreamProfile p = new StreamProfile(1600, 700, 30, 4000000, 0,
                StreamProfile.Scale.FIT, StreamProfile.Codec.H264, 80, StreamProfile.Transport.NS150GX_TCP);
        assertArrayEquals(new float[]{566.6667f, 0, 1033.3333f, 700}, p.rect(640, 960), .01f);
    }

    @Test public void cropFillsAndExtendsPastBounds() {
        StreamProfile p = new StreamProfile(848, 480, 20, 1500000, 0,
                StreamProfile.Scale.CROP, StreamProfile.Codec.H264, 80, StreamProfile.Transport.NS150GX_TCP);
        assertArrayEquals(new float[]{0, -396, 848, 876}, p.rect(640, 960), .01f);
    }

    @Test public void rotationChangesAspectBeforeFitting() {
        StreamProfile p = new StreamProfile(848, 480, 20, 1500000, 90,
                StreamProfile.Scale.FIT, StreamProfile.Codec.H264, 80, StreamProfile.Transport.NS150GX_TCP);
        assertArrayEquals(new float[]{64, 0, 784, 480}, p.rect(640, 960), .01f);
    }

    @Test public void stretchUsesWholeCanvas() {
        StreamProfile p = new StreamProfile(800, 480, 10, 1000000, 0,
                StreamProfile.Scale.STRETCH, StreamProfile.Codec.H264, 80, StreamProfile.Transport.NS150GX_TCP);
        assertArrayEquals(new float[]{0, 0, 800, 480}, p.rect(640, 960), .01f);
    }

    @Test(expected = IllegalArgumentException.class)
    public void oddSizeRejected() {
        new StreamProfile(849, 480, 20, 1500000, 0,
                StreamProfile.Scale.FIT, StreamProfile.Codec.H264, 80, StreamProfile.Transport.NS150GX_TCP);
    }

    @Test(expected = IllegalArgumentException.class)
    public void excessivePixelsRejected() {
        new StreamProfile(1920, 1920, 20, 1500000, 0,
                StreamProfile.Scale.FIT, StreamProfile.Codec.H264, 80, StreamProfile.Transport.NS150GX_TCP);
    }

    @Test(expected = IllegalArgumentException.class)
    public void nullTransportRejected() {
        new StreamProfile(848, 480, 20, 1500000, 0,
                StreamProfile.Scale.FIT, StreamProfile.Codec.H264, 80, null);
    }
}
