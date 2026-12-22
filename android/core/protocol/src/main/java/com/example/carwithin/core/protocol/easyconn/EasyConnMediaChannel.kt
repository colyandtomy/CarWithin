package com.example.carwithin.core.protocol.easyconn

import java.io.IOException
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/** 10921 media channel: 0x10 negotiation, 0x30/0x40/0x60 replies, 0x70 start, 0x72/0x80 receive-only. */
internal class EasyConnMediaChannel(private val connection: EasyConnConnection) {
    private var loggedMediaHeartbeat = false

    fun handle(socket: Socket) {
        socket.soTimeout = 0
        while (!connection.closed) {
            val request = EasyConnFraming.readAuxiliary(socket.getInputStream())
            connection.check()
            connection.rememberMedia(request.command())
            val response: ByteArray
            when (request.command()) {
                16 -> {
                    response = captureReply(request.payload())
                    val size = ByteBuffer.wrap(response).order(ByteOrder.LITTLE_ENDIAN)
                    val replyEncoder = size.getInt(0)
                    val width = size.getShort(4).toInt() and 0xffff
                    val height = size.getShort(6).toInt() and 0xffff
                    connection.setMediaSize(width, height)
                    connection.log("EasyConn 媒体协商：$width×$height encoder=$replyEncoder (resp=${response.size}B)")
                }
                48 -> response = byteArrayOf(3, 0, 0, 0, 1, 0, 0, 0)
                64 -> {
                    response = ByteArray(0)
                    if (!loggedMediaHeartbeat) {
                        loggedMediaHeartbeat = true
                        connection.log("EasyConn 10921 收到首条媒体心跳 0x40")
                    }
                }
                96 -> response = "{\"state\":0}".toByteArray(StandardCharsets.UTF_8)
                114, 128 -> continue
                112 -> {
                    if (connection.mediaWidth == 0) throw IOException("EasyConn 媒体未配置")
                    response = ByteArray(0)
                    connection.log("EasyConn 收到 0x70 推流启动请求")
                }
                else -> {
                    connection.log(
                        "EasyConn 10921 其他命令 0x" + Integer.toHexString(request.command()) +
                            " (${request.payload().size}B)"
                    )
                    continue
                }
            }
            socket.getOutputStream().write(EasyConnFraming.auxiliary(request.command() + 1, request.token(), response))
            if (request.command() == 112) connection.mediaStarted.countDown()
        }
    }

    companion object {
        /** 0x10 capture reply: align dimensions to even pixels and sanitize the encoder id. */
        @JvmStatic
        fun captureReply(payload: ByteArray): ByteArray {
            if (payload.size < 4) throw IOException("EasyConn 媒体配置过短")
            val data = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
            val width = java.lang.Short.toUnsignedInt(data.short)
            val height = java.lang.Short.toUnsignedInt(data.short)
            if (width < 240 || width > 1920 || height < 240 || height > 1080) throw IOException("EasyConn 媒体尺寸无效")
            val alignedWidth = width and 1.inv()
            val alignedHeight = (height + 1) and 1.inv()
            val encoder = if (payload.size >= 12) data.getInt(8) else 2
            return ByteBuffer.allocate(9).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(if (encoder == 0) 2 else encoder)
                .putShort(alignedWidth.toShort())
                .putShort(alignedHeight.toShort())
                .put(if (payload.size >= 30) payload[29] else 0)
                .array()
        }
    }
}
