package com.omnidownloader.app

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import com.omnidownloader.app.engine.DownloadCoordinator
import com.omnidownloader.app.engine.EnqueueStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 1-frame translucent Activity launched by DowniTileService so Android 10+
 * allows reading ClipboardManager while focused, then enqueues and closes immediately.
 */
class ClipboardGrabActivity : Activity() {

    private var handled = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || handled) return
        handled = true
        grabFromClipboard()
    }

    internal fun grabFromClipboard() {
        val clipText = runCatching {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()
        }.getOrNull()

        val url = ExternalEntrySanitizer.sanitizeExternalUrl(clipText)
        if (url == null) {
            Toast.makeText(this, "No valid link in clipboard", Toast.LENGTH_SHORT).show()
            finishAndRemoveTask()
            return
        }

        val platform = ExternalEntrySanitizer.detectPlatform(url)
        val label = ExternalEntrySanitizer.platformLabel(platform)
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                DownloadCoordinator.enqueueChecked(
                    context = applicationContext,
                    url = url,
                    platform = platform,
                    isDrop = true
                )
            }
            val msg = when (outcome.status) {
                EnqueueStatus.QUEUED -> "⚡ DOWNI: grabbing $label…"
                EnqueueStatus.DUPLICATE_ACTIVE -> "⚡ DOWNI: already grabbing this link"
                EnqueueStatus.INSUFFICIENT_STORAGE -> "Not enough free storage space"
            }
            Toast.makeText(this@ClipboardGrabActivity, msg, Toast.LENGTH_SHORT).show()
            finishAndRemoveTask()
        }
    }
}
