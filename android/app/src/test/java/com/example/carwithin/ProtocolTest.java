package com.example.carwithin;

import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class ProtocolTest {
    @Test public void avccConvertsToAnnexBAndFindsNalTypes() {
        byte[] b = Avc.annexB(new byte[]{0, 0, 0, 2, 0x67, 0x42, 0, 0, 0, 1, 0x68});
        assertArrayEquals(new byte[]{0, 0, 0, 1, 0x67, 0x42, 0, 0, 0, 1, 0x68}, b);
        assertTrue(Avc.hasNal(b, 7));
        assertTrue(Avc.hasNal(b, 8));
        assertFalse(Avc.hasNal(b, 5));
        assertArrayEquals(b, Avc.annexB(b));
    }

    @Test(expected = IllegalArgumentException.class)
    public void malformedAvccIsRejected() {
        Avc.annexB(new byte[]{0, 0, 0, 12, 0x65});
    }

    @Test public void startCodeLengthAndParameterSetExtraction() {
        byte[] annexB = new byte[]{0, 0, 1, 0x67, 0x42, 0, 0, 0, 1, 0x68, 0x01, 0, 0, 0, 1, 0x65, 0x11};
        assertEquals(3, Avc.startLength(annexB, 0));
        byte[] sps = Avc.parameterSet(annexB, 7);
        assertNotNull(sps);
        assertEquals(0x67, sps[3]);
        byte[] pps = Avc.parameterSet(annexB, 8);
        assertNotNull(pps);
        assertEquals(0x68, pps[4]);
        assertNull(Avc.parameterSet(annexB, 6));
    }

    @Test public void exactIdentityRequired() {
        Target t = new Target("DIRECT-9c4hTest", "02:00:00:00:00:AB");
        assertTrue(t.matches("DIRECT-9c4hTest", "02:00:00:00:00:ab"));
        assertFalse(t.matches("DIRECT-9c4hTest-other", "02:00:00:00:00:ab"));
        assertFalse(t.matches("DIRECT-9c4hTest", "02:00:00:00:00:ac"));
        assertTrue(t.matchesOwner("other", "DIRECT-9c4hTest", "02:00:00:00:00:ab"));
        assertFalse(t.matchesOwner("other", "DIRECT-9c4hTest", "02:00:00:00:00:ac"));
    }
}
