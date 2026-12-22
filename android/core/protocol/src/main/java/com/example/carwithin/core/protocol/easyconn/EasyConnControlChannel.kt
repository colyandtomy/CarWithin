package com.example.carwithin.core.protocol.easyconn

import org.json.JSONObject
import java.io.IOException
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** 10922 control channel: heartbeats, time sync, 0x10010 identity exchange and 0x103e0 confirmation. */
internal class EasyConnControlChannel(private val connection: EasyConnConnection) {
    private var logged10040 = false
    private var loggedHeartbeat = false
    private var loggedP2cHeartbeatAck = false

    fun handle(socket: Socket) {
        socket.soTimeout = 0
        while (!connection.closed) {
            val request = EasyConnFraming.read(socket.getInputStream(), true)
            connection.check()
            val command = request.command()
            connection.rememberControl(command)
            val replyId = request.id()
            var response: String? = null
            when (command) {
                0x10000, 0x10690, 0x70000000 -> {
                    if (command == 0x70000000) {
                        if (!loggedHeartbeat) {
                            loggedHeartbeat = true
                            connection.log("EasyConn 收到首条心跳 0x70000000")
                        }
                    } else {
                        connection.log("EasyConn 10922 收到 0x" + Integer.toHexString(command))
                    }
                }
                0x70000001 -> {
                    if (!loggedP2cHeartbeatAck) {
                        loggedP2cHeartbeatAck = true
                        connection.log("EasyConn P2C 收到首条心跳回应 0x70000001")
                    }
                    continue
                }
                0x20000 -> {
                    connection.sendControl(socket, command + 1, replyId, null)
                    continue
                }
                0x10040, 0x10430, 0x103b0, 0x104a0, 0x10630 -> {
                    if (command == 0x10040) {
                        if (!logged10040) {
                            logged10040 = true
                            connection.log("EasyConn 收到 0x10040")
                        }
                    } else {
                        connection.log("EasyConn 10922 收到 0x" + Integer.toHexString(command))
                    }
                }
                0x10600, 0x10200, 0x107a0 -> continue
                0x10450 -> {
                    connection.log("EasyConn 10922 收到时间同步 0x10450")
                    val now = System.currentTimeMillis()
                    val zone = TimeZone.getDefault()
                    val date = SimpleDateFormat("dd.MM.yyyy HH:mm:ss:SSS", Locale.ROOT)
                    date.timeZone = zone
                    response = JSONObject()
                        .put("time", now)
                        .put("currentTime", now + zone.getOffset(now))
                        .put("currentTimeZone", zone.id)
                        .put("dateTime", date.format(Date(now)))
                        .toString()
                }
                0x10010 -> {
                    val info = JSONObject(String(request.payload(), StandardCharsets.UTF_8))
                    val identity = info.optString("HUID", info.optString("huid"))
                    if (identity.isEmpty() || identity.toByteArray(StandardCharsets.UTF_8).size > 245) {
                        throw IOException("EasyConn 仪表身份无效")
                    }
                    val previous = connection.instrumentIdentity
                    if (previous != null && previous != identity) throw IOException("EasyConn 仪表身份改变")
                    val wakePackage = connection.profile.pxcPackage(connection.descriptor.packageName)
                    response = connection.identity.buildReply(identity, connection.descriptor, wakePackage)
                    connection.sendControl(socket, command + 1, replyId, response)
                    connection.markIdentified(identity)
                    connection.log("EasyConn 仪表身份已核对")
                    continue
                }
                0x103e0 -> {
                    if (connection.identified.count != 0L) throw IOException("EasyConn 未完成仪表身份交换")
                    connection.sendControl(socket, command + 1, replyId, null)
                    val requestJson = JSONObject(String(request.payload(), StandardCharsets.UTF_8))
                    val sn = requestJson.optString("sn")
                    val statusJson = JSONObject()
                        .put("isOk", true).put("errCode", 0).put("errMsg", "")
                        .put("id", sn).put("client_set", "")
                        .toString()
                    connection.sendControl(socket, 0x201c0, 0, statusJson)
                    connection.log("EasyConn 10922 已回应 0x103e0 + 0x201c0")
                    continue
                }
                else -> {
                    connection.log(
                        "EasyConn 10922 其他命令 0x" + Integer.toHexString(command) +
                            " (${request.payload().size}B)"
                    )
                    val high = command and 0xff000000.toInt()
                    if ((command and 1) != 0 || high == 0x80000000.toInt() || high == 0x60000000 ||
                        command == 0x40010 || command == 0x30020 || command == 0x30030 ||
                        command == 0x30040 || command == 0x102b0
                    ) continue
                }
            }
            connection.sendControl(socket, command + 1, replyId, response)
        }
    }
}
