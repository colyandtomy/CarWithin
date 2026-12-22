package com.example.carwithin.core.data.store

/** Minimal key-value contract so repositories stay testable without Android framework. */
interface KeyValueStore {
    fun getString(key: String): String?
    fun getInt(key: String, defaultValue: Int): Int
    fun getBoolean(key: String, defaultValue: Boolean): Boolean
    fun putString(key: String, value: String?)
    fun putInt(key: String, value: Int)
    fun putBoolean(key: String, value: Boolean)

    /** Synchronous commit used by the instrument identity repository. */
    fun commit(values: Map<String, String>): Boolean
}
