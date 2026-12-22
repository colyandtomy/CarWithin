package com.example.carwithin.core.platform.system

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/** External intent helpers for links/settings; failure toast wording matches the Activity helper. */
class SystemIntents(private val activity: Activity) {
    fun openUrl(url: String, action: String = Intent.ACTION_VIEW) {
        runCatching {
            activity.startActivity(Intent(action).apply { if (url.isNotEmpty()) data = Uri.parse(url) })
        }.onFailure {
            Toast.makeText(activity, "找不到可打开此链接的应用", Toast.LENGTH_SHORT).show()
        }
    }

    fun openSettings(action: String, data: String? = null) {
        runCatching {
            activity.startActivity(Intent(action).apply { if (!data.isNullOrEmpty()) this.data = Uri.parse(data) })
        }.onFailure {
            Toast.makeText(activity, "找不到可打开此链接的应用", Toast.LENGTH_SHORT).show()
        }
    }

    fun openAppDetails() {
        runCatching {
            activity.startActivity(
                Intent(
                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", activity.packageName, null),
                )
            )
        }
    }
}
