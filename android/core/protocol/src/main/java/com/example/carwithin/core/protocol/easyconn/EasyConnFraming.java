package com.example.carwithin.core.protocol.easyconn;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;

/** EasyConn/PXC framing shared by the KYMCO H150 control and media channels. */
public final class EasyConnFraming {
    private EasyConnFraming() {}
    public record Message(int command, int id, byte[] payload) {}
    public record Auxiliary(int command, int token, byte[] payload) {}

    public static Auxiliary readAuxiliary(InputStream in) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(exact(in, 8)).order(ByteOrder.LITTLE_ENDIAN);
        int command = b.getShort() & 65535, size = b.getShort() & 65535, token = b.getInt();
        if (size > 8192) throw new IOException("EasyConn 配套帧超出支持长度");
        return new Auxiliary(command, token, exact(in, size));
    }

    public static byte[] auxiliary(int command, int token, byte[] payload) {
        int size = payload == null ? 0 : payload.length;
        if (size > 8192) throw new IllegalArgumentException("配套帧过长");
        ByteBuffer b = ByteBuffer.allocate(8 + size).order(ByteOrder.LITTLE_ENDIAN).putShort((short) command).putShort((short) size).putInt(token);
        if (size > 0) b.put(payload);
        return b.array();
    }

    public static byte[] message(int command, String json) {
        return message(command, 0, json);
    }

    public static byte[] message(int command, int id, String json) {
        byte[] payload = json == null ? new byte[0] : json.getBytes(StandardCharsets.UTF_8);
        return messageBytes(command, id, payload);
    }

    public static byte[] messageBytes(int command, int id, byte[] payload) {
        byte[] body = payload == null ? new byte[0] : payload;
        int size = 16 + body.length;
        return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).putInt(command).putInt(size)
                .putInt(command ^ size).putInt(id).put(body).array();
    }

    public static Message read(InputStream in) throws IOException {
        return read(in, false);
    }

    public static Message read(InputStream in, boolean allowInstrumentTag) throws IOException {
        byte[] h = exact(in, 16);
        ByteBuffer b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN);
        int command = b.getInt(), size = b.getInt(), check = b.getInt(), reserved = b.getInt();
        if (size < 16 || size > 65536 || check != (command ^ size) || (!allowInstrumentTag && reserved != 0))
            throw new IOException("PXC 控制帧格式不匹配，命令 0x" + Integer.toHexString(command));
        return new Message(command, reserved, exact(in, size - 16));
    }

    public static byte[] exact(InputStream in, int size) throws IOException {
        byte[] b = new byte[size];
        int offset = 0;
        while (offset < size) {
            int n = in.read(b, offset, size - offset);
            if (n < 0) throw new EOFException("对端已关闭连接");
            offset += n;
        }
        return b;
    }
}
