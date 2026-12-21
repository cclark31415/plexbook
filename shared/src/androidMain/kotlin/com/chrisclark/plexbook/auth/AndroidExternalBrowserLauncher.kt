package com.chrisclark.plexbook.auth

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import com.chrisclark.plexbook.platform.ExternalBrowserLauncher

class AndroidExternalBrowserLauncher(
    private val context: Context
) : ExternalBrowserLauncher {

    override fun openUrl(url: String) {
        val uri = Uri.parse(url)
        val launchedCustomTab = runCatching {
            val customTabsIntent = CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build()
            customTabsIntent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            customTabsIntent.launchUrl(context, uri)
            true
        }.getOrDefault(false)

        if (!launchedCustomTab) {
            val fallback = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(fallback) }
        }
    }
}
