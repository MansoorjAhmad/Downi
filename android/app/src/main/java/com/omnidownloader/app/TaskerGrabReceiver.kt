package com.omnidownloader.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.omnidownloader.app.engine.DownloadCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Tasker / MacroDroid Intent API receiver (com.omnidownloader.GRAB).
 * Strictly D-005 compliant: validates http/https URL, strips tracking params,
 * enforces payload length cap, and whitelists format IDs.
 */
class TaskerGrabReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ExternalEntrySanitizer.ACTION_GRAB) return
        val rawUrl = intent.getStringExtra("url")
            ?: intent.getStringExtra(Intent.EXTRA_TEXT)
        val url = ExternalEntrySanitizer.sanitizeExternalUrl(rawUrl) ?: return
        val formatId = ExternalEntrySanitizer.sanitizeFormatId(intent.getStringExtra("format"))
        val platform = ExternalEntrySanitizer.detectPlatform(url)

        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                DownloadCoordinator.enqueueChecked(
                    context = context.applicationContext,
                    url = url,
                    formatId = formatId,
                    platform = platform,
                    isDrop = true
                )
            } finally {
                pending?.finish()
            }
        }
    }
}
