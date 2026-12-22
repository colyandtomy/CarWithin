package com.example.carwithin.core.protocol.easyconn

/** Device metadata included in the 0x10010 identity reply. */
data class DeviceDescriptor(
    val brand: String,
    val model: String,
    val osVersion: String,
    val packageName: String,
    val versionCode: Int,
)
