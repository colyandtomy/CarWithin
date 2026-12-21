package com.example.carwithin;

import org.junit.Test;
import java.io.*;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import static org.junit.Assert.*;

public class TailingProtocolTest {
    @Test public void auxiliaryReconfigureAndHeartbeatRemainFramed() throws Exception {
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        stream.write(TailingProtocol.auxiliary(16, 7, new byte[204]));
        stream.write(TailingProtocol.auxiliary(112, 8, null));
        stream.write(TailingProtocol.auxiliary(64, 9, null));
        stream.write(TailingProtocol.auxiliary(16, 10, new byte[376]));
        stream.write(TailingProtocol.auxiliary(112, 11, null));
        InputStream in = new ByteArrayInputStream(stream.toByteArray()) {
            @Override public synchronized int read(byte[] b, int o, int n) {
                return super.read(b, o, Math.min(n, 3));
            }
        };
        TailingProtocol.Auxiliary a = TailingProtocol.readAuxiliary(in);
        assertEquals(16, a.command());
        assertEquals(7, a.token());
        assertEquals(204, a.payload().length);
        assertEquals(112, TailingProtocol.readAuxiliary(in).command());
        assertEquals(64, TailingProtocol.readAuxiliary(in).command());
        a = TailingProtocol.readAuxiliary(in);
        assertEquals(16, a.command());
        assertEquals(10, a.token());
        assertEquals(376, a.payload().length);
        assertEquals(112, TailingProtocol.readAuxiliary(in).command());
        assertEquals(-1, in.read());
    }

    @Test(expected = IOException.class)
    public void oversizedAuxiliaryPayloadIsRejected() throws Exception {
        byte[] head = new byte[]{16, 0, 0, (byte) 0x80, 0, 0, 0, 0};
        TailingProtocol.readAuxiliary(new ByteArrayInputStream(head));
    }

    @Test public void capturedHeartbeatIsExactAndStreamsCanFragment() throws Exception {
        byte[] captured = {0, 0, 0, 112, 16, 0, 0, 0, 16, 0, 0, 112, 0, 0, 0, 0};
        assertArrayEquals(captured, TailingProtocol.message(0x70000000, null));
        InputStream fragmented = new ByteArrayInputStream(captured) {
            @Override public synchronized int read(byte[] b, int off, int len) {
                return super.read(b, off, Math.min(1, len));
            }
        };
        assertEquals(0x70000000, TailingProtocol.read(fragmented).command());
    }

    @Test public void coalescedControlFramesStaySeparate() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(TailingProtocol.message(0x10000, null));
        out.write(TailingProtocol.message(0x10010, "{}"));
        InputStream in = new ByteArrayInputStream(out.toByteArray());
        assertEquals(0x10000, TailingProtocol.read(in).command());
        assertArrayEquals(new byte[]{123, 125}, TailingProtocol.read(in).payload());
        assertEquals(-1, in.read());
    }

    @Test(expected = IOException.class)
    public void corruptLengthFailsBeforeAllocating() throws Exception {
        byte[] p = TailingProtocol.message(1, null);
        p[7] = 127;
        TailingProtocol.read(new ByteArrayInputStream(p));
    }

    @Test(expected = EOFException.class)
    public void partialHeaderFails() throws Exception {
        TailingProtocol.read(new ByteArrayInputStream(new byte[10]));
    }

    @Test public void mediaNegotiationReplyAlignsSizeAndKeepsEncoderField() throws Exception {
        byte[] request = ByteBuffer.allocate(30).order(ByteOrder.LITTLE_ENDIAN)
                .putShort((short) 800).putShort((short) 368).putInt(25).putInt(2)
                .put(new byte[17]).put((byte) 7).array();
        byte[] reply = TailingConnection.easyConnCaptureReply(request);
        ByteBuffer decoded = ByteBuffer.wrap(reply).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(9, reply.length);
        assertEquals(2, decoded.getInt(0));
        assertEquals(800, decoded.getShort(4) & 65535);
        assertEquals(368, decoded.getShort(6) & 65535);
        assertEquals(7, reply[8]);

        // Odd sizes are aligned to even encoder dimensions; encoder 0 maps to the default H.264 id.
        byte[] odd = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
                .putShort((short) 799).putShort((short) 369).putInt(1).putInt(0).array();
        ByteBuffer oddReply = ByteBuffer.wrap(TailingConnection.easyConnCaptureReply(odd)).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(2, oddReply.getInt(0));
        assertEquals(798, oddReply.getShort(4) & 65535);
        assertEquals(370, oddReply.getShort(6) & 65535);
    }

    @Test(expected = IOException.class)
    public void mediaNegotiationRejectsInvalidSize() throws Exception {
        byte[] tiny = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
                .putShort((short) 100).putShort((short) 100).array();
        TailingConnection.easyConnCaptureReply(tiny);
    }

    @Test public void controlChannelRepliesAndSkipsOneWayNotifications() throws Exception {
        List<String> logs = new ArrayList<>();
        MirrorSession.Listener listener = new MirrorSession.Listener() {
            @Override public void stats(String text) {}
            @Override public void log(String text) { synchronized (logs) { logs.add(text); } }
            @Override public void finished() {}
        };
        TailingConnection connection = new TailingConnection(null, null, StreamProfile.kymcoH150(), listener);
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            try (Socket client = new Socket("127.0.0.1", server.getLocalPort())) {
                client.setSoTimeout(1000);
                try (Socket accepted = server.accept()) {
                    Thread worker = new Thread(() -> {
                        try { connection.easyConnControl(accepted); } catch (Exception ignored) {}
                    });
                    worker.start();

                    java.util.function.BiFunction<Integer, Integer, TailingProtocol.Message> exchange = (command, id) -> {
                        try {
                            client.getOutputStream().write(TailingProtocol.message(command, id, null));
                            client.getOutputStream().flush();
                            return TailingProtocol.read(client.getInputStream(), true);
                        } catch (IOException error) {
                            throw new AssertionError(error);
                        }
                    };

                    TailingProtocol.Message primary = exchange.apply(0x10000, 1);
                    assertEquals(0x10001, primary.command());
                    assertEquals(1, primary.id());

                    TailingProtocol.Message secondary = exchange.apply(0x20000, 4);
                    assertEquals(0x20001, secondary.command());
                    assertEquals(4, secondary.id());

                    TailingProtocol.Message capabilities = exchange.apply(0x10040, 6);
                    assertEquals(0x10041, capabilities.command());
                    assertEquals(0, capabilities.payload().length);

                    TailingProtocol.Message time = exchange.apply(0x10450, 8);
                    assertEquals(0x10451, time.command());
                    String body = new String(time.payload(), java.nio.charset.StandardCharsets.UTF_8);
                    assertTrue(body.contains("currentTime"));
                    assertTrue(body.contains("dateTime"));

                    // One-way 0x102b0 notification must not emit 0x102b1 ahead of 0x10431.
                    client.getOutputStream().write(TailingProtocol.message(0x102b0, 9, "{\"tbox\":{\"sn\":\"(null)\"}}"));
                    TailingProtocol.Message status = exchange.apply(0x10430, 10);
                    assertEquals(0x10431, status.command());
                    assertEquals(10, status.id());
                    assertEquals(0, status.payload().length);

                    client.close();
                    worker.join(1000);
                    assertFalse(worker.isAlive());
                }
            }
        }
    }
}
