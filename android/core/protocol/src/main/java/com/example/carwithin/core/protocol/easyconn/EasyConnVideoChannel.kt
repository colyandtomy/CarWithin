package com.example.carwithin.core.protocol.easyconn

import com.example.carwithin.core.protocol.avc.Avc
import java.io.IOException
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

/** 10920 video channel: the instrument pulls each frame with 0x72; frames are 4-byte LE length + Annex-B. */
internal class EasyConnVideoChannel(private val connection: EasyConnConnection) {
    @Volatile private var video: Socket? = null
    private var framesSent = 0

    fun attach(socket: Socket): Boolean {
        if (video != null) return false
        video = socket
        return true
    }

    fun sendFrame(annexB: ByteArray) {
        connection.check()
        val socket = video ?: throw IOException("EasyConn视频通道未连接")
        socket.soTimeout = 5000
        if (annexB.size < 5 || annexB.size > 8 * 1024 * 1024 || Avc.startLength(annexB, 0) == 0) {
            throw IOException("EasyConn H.264 帧格式无效")
        }
        val frame = if (Avc.startLength(annexB, 0) == 3) Avc.join(ByteArray(1), annexB) else annexB
        val request = EasyConnFraming.readAuxiliary(socket.getInputStream())
        connection.check()
        if (request.command() != 114 || request.payload().isNotEmpty()) {
            throw IOException("EasyConn 拉帧格式无效")
        }
        val out = socket.getOutputStream()
        out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(frame.size).array())
        out.write(frame)
        out.flush()
        framesSent++
        if (framesSent == 1) {
            val head = StringBuilder()
            val count = minOf(12, frame.size)
            for (i in 0 until count) {
                if (i > 0) head.append(' ')
                head.append(String.format(Locale.ROOT, "%02x", frame[i].toInt() and 0xff))
            }
            connection.log("EasyConn 第 1 帧 H.264 已发送（${frame.size} 字节，头=[$head]）")
        } else if (framesSent <= 3 || framesSent % 60 == 0) {
            connection.log("EasyConn 第 $framesSent 帧 H.264 已发送（${frame.size} 字节）")
        }
    }

    fun cancelVideoRead() {
        // Wake a blocked frame request. The session worker still owns the control channel.
        val socket = video ?: return
        try {
            socket.shutdownInput()
        } catch (_: IOException) {
        }
    }
}
