package com.example.carwithin.core.model.log

/** Minimal logging port implemented by the engine; also usable by protocol and media. */
fun interface LogSink {
    fun log(message: String)
}
