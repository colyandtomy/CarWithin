package com.example.carwithin.core.platform.system

import android.app.Activity
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import java.util.UUID

/** Dynamic shortcut registration/forwarding matching the verified CarLifeShortcut trampoline. */
object ShortcutManagerGateway {
    enum class Command(val id: String, val label: String) {
        START("start_carlife", "启动 CarLife"),
        STOP("stop_carlife", "停止 CarLife"),
    }

    private const val REQUEST = "com.example.carwithin.extra.CARLIFE_SHORTCUT_REQUEST"
    // Give the trampoline its own short-lived task. Reusing a finished shortcut task
    // can bring its existing main window forward without delivering the command again.
    private const val ENTRY_FLAGS = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK
    private var pending: Pair<String, Command>? = null

    fun publish(activity: Activity, entryActivityClass: Class<*>, iconFor: (Command) -> Int) {
        val manager = activity.getSystemService(ShortcutManager::class.java) ?: return
        runCatching {
            if (manager.isRateLimitingActive || manager.maxShortcutCountPerActivity < Command.entries.size) return
            val registered = manager.dynamicShortcuts
            if (Command.entries.all { command ->
                    registered.any { shortcut ->
                        shortcut.id == command.id && shortcut.intent?.flags == ENTRY_FLAGS
                    }
                }
            ) return
            manager.addDynamicShortcuts(Command.entries.map { command ->
                ShortcutInfo.Builder(activity, command.id)
                    .setShortLabel(command.label)
                    .setIcon(Icon.createWithResource(activity, iconFor(command)))
                    .setIntent(
                        Intent(activity, entryActivityClass)
                            .setAction(command.id)
                            .addFlags(ENTRY_FLAGS)
                    )
                    .build()
            })
        }
    }

    fun forward(activity: Activity, mainActivityClass: Class<*>, command: Command) {
        val request = UUID.randomUUID().toString()
        pending = request to command
        activity.startActivity(
            Intent(activity, mainActivityClass)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
                .putExtra(REQUEST, request)
        )
    }

    fun consume(intent: Intent): Command? {
        val (request, command) = pending ?: return null
        if (intent.getStringExtra(REQUEST) != request) return null
        // A request is usable once, only after the private shortcut Activity issues it.
        pending = null
        intent.removeExtra(REQUEST)
        return command
    }
}
