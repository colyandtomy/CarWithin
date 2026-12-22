package com.example.carwithin

import android.app.Activity
import android.os.Bundle
import com.example.carwithin.core.platform.system.ShortcutManagerGateway

/** Private trampoline activity opened by the dynamic shortcut; forwards once to MainActivity. */
class CarLifeShortcutActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ShortcutManagerGateway.Command.entries.firstOrNull { it.id == intent.action }?.let {
            ShortcutManagerGateway.forward(this, MainActivity::class.java, it)
        }
        finish()
    }
}
