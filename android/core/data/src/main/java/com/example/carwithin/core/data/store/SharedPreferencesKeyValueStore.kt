package com.example.carwithin.core.data.store

import android.content.Context
import android.content.SharedPreferences

class SharedPreferencesKeyValueStore(private val preferences: SharedPreferences) : KeyValueStore {
    constructor(context: Context, name: String) : this(context.getSharedPreferences(name, Context.MODE_PRIVATE))

    override fun getString(key: String): String? = preferences.getString(key, null)
    override fun getInt(key: String, defaultValue: Int): Int = preferences.getInt(key, defaultValue)
    override fun getBoolean(key: String, defaultValue: Boolean): Boolean = preferences.getBoolean(key, defaultValue)
    override fun putString(key: String, value: String?) {
        preferences.edit().putString(key, value).apply()
    }

    override fun putInt(key: String, value: Int) {
        preferences.edit().putInt(key, value).apply()
    }

    override fun putBoolean(key: String, value: Boolean) {
        preferences.edit().putBoolean(key, value).apply()
    }

    override fun commit(values: Map<String, String>): Boolean {
        val editor = preferences.edit()
        for ((key, value) in values) editor.putString(key, value)
        return editor.commit()
    }
}
