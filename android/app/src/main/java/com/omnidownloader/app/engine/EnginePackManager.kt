package com.omnidownloader.app.engine

import android.content.Context
import com.omnidownloader.app.BuildConfig
import com.omnidownloader.app.DowniNativeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/**
 * B1 foundation: a signed-by-checksum engine pack can replace the bundled
 * extractor without shipping a new APK.
 *
 * Safety model (matches Q1 updates, no new keys and no server-side user data):
 *  - manifest and zip come from GitHub release assets over HTTPS, host-allowlisted
 *  - the zip's SHA-256 must match the manifest exactly, verified before extraction
 *  - every zip entry is path-checked before writing (no traversal, no absolute paths)
 *  - extraction is staged then renamed atomically; failures delete the staged files
 *
 * This component is intentionally NOT wired into PythonEngine yet. Activation
 * changes which Python module is imported and must be verified on a real device
 * before it can be enabled. Until then the bundled engine is always used.
 */
object EnginePackManager {
    const val MANIFEST_ASSET = "engine-pack.json"
    private const val PACK_ROOT = "engine_pack"
    private const val ACTIVE_MARKER = "active.version"
    private const val PREVIOUS_MARKER = "previous.version"
    private const val FAILED_MARKER = "failed.version"
    private const val GITHUB_REPO = "MansoorjAhmad/Downi"

    data class Manifest(val version: String, val asset: String, val sha256: String)
    data class ActivationResult(
        val usedPack: Boolean,
        val activeVersion: String?,
        val rolledBackFrom: String? = null
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val SHA_HEX = Regex("^[0-9a-fA-F]{64}$")

    /** Plain regex field read keeps this pure enough to unit-test on the JVM. */
    internal fun parseManifest(json: String): Manifest? {
        fun field(name: String): String {
            val match = Regex("\"$name\"\\s*:\\s*\"([^\"]*)\"").find(json) ?: return ""
            return match.groupValues[1].trim()
        }
        val version = field("version")
        val asset = field("asset")
        val sha = field("sha256").uppercase()
        if (version.isBlank() || asset.isBlank() || !SHA_HEX.matches(sha)) return null
        if (asset.contains("..") || asset.contains("/") || asset.contains("\\")) return null
        return Manifest(version, asset, sha)
    }

    /** Reject path traversal and absolute paths before any zip entry is written. */
    internal fun isSafeEntry(name: String): Boolean {
        if (name.isBlank()) return false
        if (name.startsWith("/") || name.startsWith("\\")) return false
        if (name.contains("..")) return false
        if (name.contains("\u0000")) return false
        return true
    }

    private fun packsDir(context: Context) = File(context.filesDir, PACK_ROOT)
    private fun markerFile(context: Context) = File(packsDir(context), ACTIVE_MARKER)
    private fun previousMarkerFile(context: Context) = File(packsDir(context), PREVIOUS_MARKER)
    private fun failedMarkerFile(context: Context) = File(packsDir(context), FAILED_MARKER)

    fun activeVersion(context: Context): String? =
        runCatching { markerFile(context).takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotBlank() } }
            .getOrNull()

    fun previousVersion(context: Context): String? =
        runCatching { previousMarkerFile(context).takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotBlank() } }
            .getOrNull()

    fun failedVersion(context: Context): String? =
        runCatching { failedMarkerFile(context).takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotBlank() } }
            .getOrNull()

    fun activePackDir(context: Context): File? {
        val ver = activeVersion(context) ?: return null
        if (ver == failedVersion(context)) return null
        return File(packsDir(context), ver).takeIf { it.isDirectory }
    }

    suspend fun fetchManifest(): Manifest? = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("https://api.github.com/repos/$GITHUB_REPO/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "DOWNI/${BuildConfig.VERSION_NAME}")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@withContext null
            val body = resp.body?.string() ?: return@withContext null
            val assets = Regex("\"browser_download_url\"\\s*:\\s*\"([^\"]+)\"")
                .findAll(body).map { it.groupValues[1] }.toList()
            val manifestUrl = assets.firstOrNull {
                it.contains("$MANIFEST_ASSET", ignoreCase = true) && DowniNativeUtils.isAllowedUpdateUrl(it)
            } ?: return@withContext null
            val mReq = Request.Builder().url(manifestUrl).build()
            client.newCall(mReq).execute().use { mResp ->
                if (!mResp.isSuccessful) return@withContext null
                parseManifest(mResp.body?.string().orEmpty())
            }
        }
    }

    suspend fun install(context: Context, manifest: Manifest, zipUrl: String): Boolean =
        withContext(Dispatchers.IO) {
            if (!DowniNativeUtils.isAllowedUpdateUrl(zipUrl)) return@withContext false
            val temp = File(context.cacheDir, "engine-pack-${manifest.version}.zip")
            val digest = MessageDigest.getInstance("SHA-256")
            try {
                client.newCall(Request.Builder().url(zipUrl).build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext false
                    val body = resp.body ?: return@withContext false
                    val buffer = ByteArray(16 * 1024)
                    body.byteStream().use { input ->
                        FileOutputStream(temp).use { output ->
                            while (true) {
                                val n = input.read(buffer)
                                if (n <= 0) break
                                output.write(buffer, 0, n)
                                digest.update(buffer, 0, n)
                            }
                        }
                    }
                }
                if (!temp.isFile || temp.length() == 0L) return@withContext false
                val actual = digest.digest().joinToString("") { "%02X".format(it.toInt() and 0xFF) }
                if (actual != manifest.sha256) return@withContext false
                if (manifest.version == failedVersion(context)) return@withContext false

                val root = packsDir(context)
                val staged = File(root, "incoming-${manifest.version}")
                val finalDir = File(root, manifest.version)
                if (staged.exists()) staged.deleteRecursively()
                staged.mkdirs()
                ZipInputStream(temp.inputStream()).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        if (entry.isDirectory) continue
                        if (!isSafeEntry(entry.name)) {
                            staged.deleteRecursively()
                            return@withContext false
                        }
                        val out = File(staged, entry.name)
                        if (!out.canonicalPath.startsWith(staged.canonicalPath)) {
                            staged.deleteRecursively()
                            return@withContext false
                        }
                        out.parentFile?.mkdirs()
                        FileOutputStream(out).use { it.write(zip.readBytes()) }
                        zip.closeEntry()
                    }
                }
                val extractedFiles = staged.walkTopDown().count { it.isFile }
                if (extractedFiles == 0) {
                    staged.deleteRecursively()
                    return@withContext false
                }
                if (finalDir.exists()) finalDir.deleteRecursively()
                if (!staged.renameTo(finalDir)) return@withContext false
                val currentActive = activeVersion(context)
                if (!currentActive.isNullOrBlank() && currentActive != manifest.version) {
                    previousMarkerFile(context).writeText(currentActive)
                }
                markerFile(context).writeText(manifest.version)
                true
            } finally {
                temp.delete()
            }
        }

    /**
     * Crash-safe activation: validates the active pack before letting PythonEngine
     * rely on it. If validation throws or returns false, rolls back to the previous
     * good pack (or clears to the bundled engine) and records failed.version.
     */
    fun verifyAndActivate(
        context: Context,
        validator: (File) -> Boolean
    ): ActivationResult {
        val candidate = activeVersion(context)
            ?: return ActivationResult(usedPack = false, activeVersion = null)
        if (candidate == failedVersion(context)) {
            val restored = rollback(context)
            return ActivationResult(usedPack = false, activeVersion = restored, rolledBackFrom = candidate)
        }
        val dir = File(packsDir(context), candidate)
        if (!dir.isDirectory) {
            val restored = rollback(context)
            return ActivationResult(usedPack = false, activeVersion = restored, rolledBackFrom = candidate)
        }
        val ok = runCatching { validator(dir) }.getOrDefault(false)
        if (ok) {
            return ActivationResult(usedPack = true, activeVersion = candidate)
        }
        val restored = rollback(context)
        return ActivationResult(usedPack = false, activeVersion = restored, rolledBackFrom = candidate)
    }

    fun rollback(context: Context): String? {
        val bad = activeVersion(context)
        if (!bad.isNullOrBlank()) {
            runCatching {
                packsDir(context).mkdirs()
                failedMarkerFile(context).writeText(bad)
                File(packsDir(context), bad).deleteRecursively()
                File(packsDir(context), "incoming-$bad").deleteRecursively()
            }
        }
        val prev = previousVersion(context)?.takeIf { ver ->
            ver != bad && File(packsDir(context), ver).isDirectory
        }
        return if (prev != null) {
            markerFile(context).writeText(prev)
            previousMarkerFile(context).delete()
            prev
        } else {
            markerFile(context).delete()
            previousMarkerFile(context).delete()
            null
        }
    }

    /**
     * Final wiring step, deliberately not called yet: prepend the active pack
     * directory to Python's sys.path and reload the downloader module so the
     * pack version wins over the bundled one. Requires a real-device pass.
     */
    fun activationSnippet(packDir: File): String =
        "import sys; sys.path.insert(0, '${packDir.absolutePath}'); " +
            "sys.modules.pop('downloader', None)"
}
