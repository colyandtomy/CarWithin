package com.example.carwithin;

import android.os.Build;
import android.util.Base64;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.*;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.Cipher;

/** EasyConn/PXC TCP session for KYMCO H150 (NS150GX dialect). */
final class TailingConnection implements AutoCloseable {
    private final P2pController.Route route;
    private final MirrorSession.Listener listener;
    private final StreamProfile profile;
    private final List<Closeable> resources = new CopyOnWriteArrayList<>();
    private final ExecutorService threads = Executors.newCachedThreadPool();
    private final CountDownLatch identified = new CountDownLatch(1), videoArrived = new CountDownLatch(1), mediaStarted = new CountDownLatch(1);
    private String phoneId;
    private int easyConnFramesSent;
    private final Set<String> controlCodes = new LinkedHashSet<>();
    private final Set<String> mediaCodes = new LinkedHashSet<>();
    private boolean summaryLogged;
    private boolean logged10040;
    private boolean loggedHeartbeat;
    private boolean loggedP2cHeartbeatAck;
    private boolean loggedMediaHeartbeat;
    private volatile int mediaWidth, mediaHeight;
    private volatile boolean closed;
    private volatile Socket video;
    private volatile IOException failure;
    private final android.content.Context context;
    private KeyPair keys;
    private volatile String instrumentIdentity;

    private synchronized void remember(Set<String> codes, int command) {
        if (codes.size() < 32) codes.add("0x" + Integer.toHexString(command));
    }

    private synchronized void logSummary() {
        if (summaryLogged || (controlCodes.isEmpty() && mediaCodes.isEmpty())) return;
        summaryLogged = true;
        listener.log("EasyConn 命令汇总 10922=" + controlCodes + " 10921=" + mediaCodes);
    }

    int mediaWidth() { return mediaWidth; }
    int mediaHeight() { return mediaHeight; }

    TailingConnection(android.content.Context context, P2pController.Route route, StreamProfile profile, MirrorSession.Listener listener) {
        this.context = context;
        this.route = route;
        this.profile = profile;
        this.listener = listener;
    }

    private <T extends Closeable> T track(T c) throws IOException {
        resources.add(c);
        if (closed) { c.close(); throw new IOException("EasyConn会话已停止"); }
        return c;
    }

    void start() throws Exception {
        loadIdentity();
        // All listeners must exist before announcing the phone to the instrument.
        for (int port : new int[]{10922, 10921, 10920}) {
            ServerSocket server = track(new ServerSocket());
            server.setReuseAddress(true);
            try {
                server.bind(new InetSocketAddress(route.local(), port));
            } catch (BindException e) {
                throw new IOException("EasyConn TCP " + port + "被占用，请退出官方App投屏后重试", e);
            }
            threads.execute(() -> accept(server, port));
        }
        listener.stats("EasyConn Wi-Fi 已连接 · 正在协商投屏会话");
        boolean allowReverse = profile.hondaWake();
        for (int attempt = 1; ; attempt++) {
            check();
            if (allowReverse && identified.getCount() == 0) break;
            try (Socket s = outbound(10930)) {
                String packageName = profile.pxcPackage(context.getPackageName());
                s.getOutputStream().write(TailingProtocol.message(0x70000010, new JSONObject()
                    .put("phoneType", "Android").put("packageName", packageName).toString()));
                TailingProtocol.Message reply = TailingProtocol.read(s.getInputStream(), true);
                if (reply.command() != 0x70000011 || !json(reply).optBoolean("status"))
                    throw new IOException("仪表未接受投屏连接请求");
                listener.log("EasyConn 10930 唤醒成功");
                break;
            } catch (IOException error) {
                listener.log("EasyConn 10930 第 " + attempt + " 次连接失败：" + error.getMessage());
                if (closed) throw error;
                // A valid reverse identity exchange can finish while the wake probe is timing out.
                if (allowReverse && identified.await(1200, TimeUnit.MILLISECONDS)) break;
                if (attempt == 4) throw error;
            }
        }
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (!closed && failure == null && (identified.getCount() != 0 || videoArrived.getCount() != 0 || mediaStarted.getCount() != 0)) {
            if (System.nanoTime() >= deadline)
                throw new SocketTimeoutException("EasyConn会话未就绪，请退出官方投屏后重试；必要时重新连接仪表");
            Thread.sleep(50);
        }
        check();
        listener.log("EasyConn投屏会话已就绪：TCP10920，等待逐帧反馈");
    }

    private void loadIdentity() throws Exception {
        synchronized (TailingConnection.class) {
            // NS150GX/KYMCO EasyConn uses RSA-2048. Keep the original preference name and storage
            // format so an existing installation keeps the same phone identity.
            android.content.SharedPreferences prefs = context.getSharedPreferences("zeeho_identity_2048", android.content.Context.MODE_PRIVATE);
            String pub = prefs.getString("public", null), priv = prefs.getString("private", null);
            if (pub != null && priv != null) {
                KeyFactory f = KeyFactory.getInstance("RSA");
                keys = new KeyPair(f.generatePublic(new X509EncodedKeySpec(Base64.decode(pub, Base64.NO_WRAP))),
                    f.generatePrivate(new PKCS8EncodedKeySpec(Base64.decode(priv, Base64.NO_WRAP))));
            } else {
                KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
                g.initialize(2048);
                keys = g.generateKeyPair();
            }
            phoneId = prefs.getString("phone_id", null);
            if (phoneId == null) phoneId = UUID.randomUUID().toString();
            if (!prefs.edit().putString("public", Base64.encodeToString(keys.getPublic().getEncoded(), Base64.NO_WRAP))
                .putString("private", Base64.encodeToString(keys.getPrivate().getEncoded(), Base64.NO_WRAP))
                .putString("phone_id", phoneId).commit())
                throw new IOException("无法保存本机仪表身份");
        }
    }

    private Socket outbound(int port) throws IOException {
        Socket s = track(new Socket());
        if (route.network() != null) route.network().bindSocket(s);
        s.bind(new InetSocketAddress(route.local(), 0));
        s.connect(new InetSocketAddress(route.remote(), port), 3000);
        s.setSoTimeout(3000);
        return s;
    }

    private void accept(ServerSocket server, int port) {
        try {
            while (!closed) {
                Socket s = track(server.accept());
                if (!route.remote().equals(s.getInetAddress())) { s.close(); continue; }
                s.setTcpNoDelay(true);
                s.setSoTimeout(10000);
                if (port == 10920) {
                    if (video != null) { s.close(); continue; }
                    video = s;
                    videoArrived.countDown();
                    listener.log("EasyConn 10920 视频通道已接入");
                } else {
                    listener.log("EasyConn " + port + " 通道已接入");
                    threads.execute(() -> handle(s, port));
                }
            }
        } catch (Exception e) {
            if (!closed) {
                listener.log("EasyConn " + port + " 通道异常：" + e.getClass().getSimpleName() + " / " + e.getMessage());
            }
            fail(e);
        }
    }

    private void handle(Socket s, int port) {
        try {
            if (port == 10921) easyConnMedia(s);
            else easyConnControl(s);
        } catch (Exception e) {
            if (!closed) {
                listener.log("EasyConn " + port + " 通道异常：" + e.getClass().getSimpleName() + " / " + e.getMessage());
            }
            fail(e);
        }
    }

    private void sendControl(Socket s, int command, String json) throws IOException {
        sendControl(s, command, 0, json);
    }

    private void sendControl(Socket s, int command, int identifier, String json) throws IOException {
        synchronized (s) {
            s.getOutputStream().write(TailingProtocol.message(command, identifier, json));
            s.getOutputStream().flush();
        }
    }

    private static JSONObject json(TailingProtocol.Message m) throws Exception {
        return new JSONObject(new String(m.payload(), StandardCharsets.UTF_8));
    }

    void easyConnControl(Socket socket) throws Exception {
        socket.setSoTimeout(0);
        while (!closed) {
            TailingProtocol.Message request = TailingProtocol.read(socket.getInputStream(), true);
            check();
            int command = request.command();
            remember(controlCodes, command);
            int replyId = request.id();
            String response = null;
            switch (command) {
                case 0x10000, 0x10690, 0x70000000 -> {
                    if (command == 0x70000000) {
                        if (!loggedHeartbeat) {
                            loggedHeartbeat = true;
                            listener.log("EasyConn 收到首条心跳 0x70000000");
                        }
                    } else {
                        listener.log("EasyConn 10922 收到 0x" + Integer.toHexString(command));
                    }
                }
                case 0x70000001 -> {
                    if (!loggedP2cHeartbeatAck) {
                        loggedP2cHeartbeatAck = true;
                        listener.log("EasyConn P2C 收到首条心跳回应 0x70000001");
                    }
                    continue;
                }
                case 0x20000 -> {
                    sendControl(socket, command + 1, replyId, null);
                    continue;
                }
                case 0x10040, 0x10430, 0x103b0, 0x104a0, 0x10630 -> {
                    if (command == 0x10040) {
                        if (!logged10040) {
                            logged10040 = true;
                            listener.log("EasyConn 收到 0x10040");
                        }
                    } else {
                        listener.log("EasyConn 10922 收到 0x" + Integer.toHexString(command));
                    }
                }
                case 0x10600, 0x10200, 0x107a0 -> {
                    continue;
                }
                case 0x10450 -> {
                    listener.log("EasyConn 10922 收到时间同步 0x10450");
                    long now = System.currentTimeMillis();
                    TimeZone zone = TimeZone.getDefault();
                    java.text.SimpleDateFormat date = new java.text.SimpleDateFormat("dd.MM.yyyy HH:mm:ss:SSS", Locale.ROOT);
                    date.setTimeZone(zone);
                    response = new JSONObject().put("time", now).put("currentTime", now + zone.getOffset(now))
                        .put("currentTimeZone", zone.getID()).put("dateTime", date.format(new Date(now))).toString();
                }
                case 0x10010 -> {
                    JSONObject info = json(request);
                    String identity = info.optString("HUID", info.optString("huid"));
                    if (identity.isEmpty() || identity.getBytes(StandardCharsets.UTF_8).length > 245)
                        throw new IOException("EasyConn 仪表身份无效");
                    if (instrumentIdentity != null && !instrumentIdentity.equals(identity))
                        throw new IOException("EasyConn 仪表身份改变");
                    Cipher rsa = Cipher.getInstance("RSA/ECB/PKCS1Padding");
                    rsa.init(Cipher.ENCRYPT_MODE, keys.getPrivate());
                    byte[] signed = rsa.doFinal(identity.getBytes(StandardCharsets.UTF_8));
                    JSONObject replyObj = new JSONObject().put("pxcVersion", "1.0.2").put("phoneUUID", phoneId)
                        .put("phoneBrand", Build.BRAND).put("phoneModel", Build.MODEL).put("phoneOs", "Android")
                        .put("phoneOsVersion", Build.VERSION.RELEASE).put("package", profile.pxcPackage(context.getPackageName()))
                        .put("versionCode", BuildConfig.VERSION_CODE).put("token", 0)
                        .put("pubkey", Base64.encodeToString(keys.getPublic().getEncoded(), Base64.NO_WRAP))
                        .put("encryptedHUID", Base64.encodeToString(signed, Base64.NO_WRAP))
                        .put("bluetoothName", "CarWithin").put("supportH264IFrame", true)
                        .put("supportFunction", 0)
                        .put("appVersionFingerPrint", "carwithin");
                    response = replyObj.toString();
                    sendControl(socket, command + 1, replyId, response);
                    instrumentIdentity = identity;
                    identified.countDown();
                    listener.log("EasyConn 仪表身份已核对");
                    continue;
                }
                case 0x103e0 -> {
                    if (identified.getCount() != 0) throw new IOException("EasyConn 未完成仪表身份交换");
                    sendControl(socket, command + 1, replyId, null);
                    JSONObject reqJson = json(request);
                    String sn = reqJson.optString("sn");
                    String statusJson = new JSONObject().put("isOk", true).put("errCode", 0).put("errMsg", "")
                        .put("id", sn).put("client_set", "").toString();
                    sendControl(socket, 0x201c0, statusJson);
                    listener.log("EasyConn 10922 已回应 0x103e0 + 0x201c0");
                    continue;
                }
                default -> {
                    listener.log("EasyConn 10922 其他命令 0x" + Integer.toHexString(command) + " (" + request.payload().length + "B)");
                    int high = command & 0xff000000;
                    if ((command & 1) != 0 || high == 0x80000000 || high == 0x60000000 ||
                        command == 0x40010 || command == 0x30020 || command == 0x30030 ||
                        command == 0x30040 || command == 0x102b0) continue;
                }
            }
            sendControl(socket, command + 1, replyId, response);
        }
    }

    static byte[] easyConnCaptureReply(byte[] payload) throws IOException {
        if (payload.length < 4) throw new IOException("EasyConn 媒体配置过短");
        ByteBuffer data = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN);
        int width = Short.toUnsignedInt(data.getShort()), height = Short.toUnsignedInt(data.getShort());
        if (width < 240 || width > 1920 || height < 240 || height > 1080) throw new IOException("EasyConn 媒体尺寸无效");
        int alignedWidth = width & ~1;
        int alignedHeight = (height + 1) & ~1;
        int encoder = payload.length >= 12 ? data.getInt(8) : 2;
        return ByteBuffer.allocate(9).order(ByteOrder.LITTLE_ENDIAN).putInt(encoder == 0 ? 2 : encoder)
            .putShort((short) alignedWidth).putShort((short) alignedHeight)
            .put(payload.length >= 30 ? payload[29] : (byte) 0).array();
    }

    private void easyConnMedia(Socket socket) throws Exception {
        socket.setSoTimeout(0);
        while (!closed) {
            var request = TailingProtocol.readAuxiliary(socket.getInputStream());
            check();
            remember(mediaCodes, request.command());
            byte[] response;
            switch (request.command()) {
                case 16 -> {
                    response = easyConnCaptureReply(request.payload());
                    ByteBuffer size = ByteBuffer.wrap(response).order(ByteOrder.LITTLE_ENDIAN);
                    int replyEncoder = size.getInt(0);
                    int width = Short.toUnsignedInt(size.getShort(4)), height = Short.toUnsignedInt(size.getShort(6));
                    synchronized (this) {
                        if (mediaWidth != 0 && (width != mediaWidth || height != mediaHeight))
                            throw new IOException("EasyConn 会话内媒体尺寸改变");
                        mediaWidth = width;
                        mediaHeight = height;
                    }
                    listener.log("EasyConn 媒体协商：" + width + "×" + height + " encoder=" + replyEncoder + " (resp=" + response.length + "B)");
                }
                case 48 -> response = new byte[]{3, 0, 0, 0, 1, 0, 0, 0};
                case 64 -> {
                    response = new byte[0];
                    if (!loggedMediaHeartbeat) {
                        loggedMediaHeartbeat = true;
                        listener.log("EasyConn 10921 收到首条媒体心跳 0x40");
                    }
                }
                case 96 -> response = "{\"state\":0}".getBytes(StandardCharsets.UTF_8);
                case 114, 128 -> {
                    continue;
                }
                case 112 -> {
                    if (mediaWidth == 0) throw new IOException("EasyConn 媒体未配置");
                    response = new byte[0];
                    listener.log("EasyConn 收到 0x70 推流启动请求");
                }
                default -> {
                    listener.log("EasyConn 10921 其他命令 0x" + Integer.toHexString(request.command()) + " (" + request.payload().length + "B)");
                    continue;
                }
            }
            socket.getOutputStream().write(TailingProtocol.auxiliary(request.command() + 1, request.token(), response));
            if (request.command() == 112) mediaStarted.countDown();
        }
    }

    void sendAvc(byte[] annexB) throws IOException {
        check();
        Socket s = video;
        if (s == null) throw new IOException("EasyConn视频通道未连接");
        s.setSoTimeout(5000);
        if (annexB.length < 5 || annexB.length > 8 * 1024 * 1024 || Avc.startLength(annexB, 0) == 0)
            throw new IOException("EasyConn H.264 帧格式无效");
        if (Avc.startLength(annexB, 0) == 3) annexB = Avc.join(new byte[1], annexB);
        var request = TailingProtocol.readAuxiliary(s.getInputStream());
        check();
        if (request.command() != 114 || request.payload().length != 0)
            throw new IOException("EasyConn 拉帧格式无效");
        var out = s.getOutputStream();
        out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(annexB.length).array());
        out.write(annexB);
        out.flush();
        easyConnFramesSent++;
        if (easyConnFramesSent == 1) {
            StringBuilder head = new StringBuilder();
            int n = Math.min(12, annexB.length);
            for (int i = 0; i < n; i++) {
                if (i > 0) head.append(' ');
                head.append(String.format(Locale.ROOT, "%02x", annexB[i] & 0xff));
            }
            listener.log("EasyConn 第 1 帧 H.264 已发送（" + annexB.length + " 字节，头=[" + head + "]）");
        } else if (easyConnFramesSent <= 3 || easyConnFramesSent % 60 == 0) {
            listener.log("EasyConn 第 " + easyConnFramesSent + " 帧 H.264 已发送（" + annexB.length + " 字节）");
        }
    }

    void cancelVideoRead() {
        Socket socket = video;
        // Wake a blocked frame request. The session worker still owns the control channel.
        if (socket != null) try { socket.shutdownInput(); } catch (IOException ignored) {}
    }

    private void check() throws IOException {
        if (failure != null) throw failure;
        if (closed) throw new IOException("EasyConn会话已停止");
    }

    private void fail(Exception e) {
        synchronized (this) {
            if (closed || failure != null) return;
            failure = e instanceof IOException ? (IOException) e : new IOException(e);
        }
        close();
    }

    @Override public void close() {
        closed = true;
        logSummary();
        for (Closeable resource : resources) {
            try { resource.close(); } catch (IOException ignored) {}
        }
        threads.shutdownNow();
    }
}
