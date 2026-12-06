package com.omnidownloader.app.updater

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import com.omnidownloader.app.BuildConfig
import com.omnidownloader.app.DowniNativeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class ReleaseInfo(
    val versionName: String,
    val apkUrl: String,
    val notes: String,
    val isNewer: Boolean,
    val expectedSha256: String? = null
)

object AppUpdater {
    private const val GITHUB_REPO = "MansoorjAhmad/Downi"

    /**
     * SHA-256 of the v4.0.0 release signing certificate (see CHANGELOG §8.8).
     * An update built with any other key is refused before install.
     */
    private const val RELEASE_CERT_SHA256 =
        "431131731D7B26DADDD6C6FFA3EF337853F30A63DECBB863BCEC2A61BB0785E5"

    private val SHA256_PATTERN = Regex("""SHA-?256[:\s`]*([0-9a-fA-F]{64})""", RegexOption.IGNORE_CASE)
    private val BARE_SHA256 = Regex("""\b[0-9a-fA-F]{64}\b""")

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    /** Pull the checksum from either a release-note line or a `.sha256` asset body. */
    internal fun parseSha256(text: String?): String? = text?.let {
        SHA256_PATTERN.find(it)?.groupValues?.get(1) ?: BARE_SHA256.find(it)?.value
    }?.uppercase()

    suspend fun checkLatest(): ReleaseInfo? = withContext(Dispatchers.IO) {
        val apiReq = Request.Builder()
            .url("https://api.github.com/repos/$GITHUB_REPO/releases/latest")
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("Accept", "application/vnd.github+json")
            .header("Cache-Control", "no-cache")
            .header("User-Agent", "DOWNI/${BuildConfig.VERSION_NAME}")
            .build()
        runCatching {
            client.newCall(apiReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string() ?: return@use null
                val json = JSONObject(body)
                val rawTag = json.optString("tag_name", "").trim()
                val tag = rawTag.removePrefix("v").removePrefix("V").trim()
                val assets = json.optJSONArray("assets") ?: return@use null
                var apkUrl = ""
                var checksumUrl = ""
                for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    val name = a.optString("name", "")
                    val dl = a.optString("browser_download_url", "")
                    if (!DowniNativeUtils.isAllowedUpdateUrl(dl)) continue
                    when {
                        name.endsWith(".apk", ignoreCase = true) && apkUrl.isBlank() -> apkUrl = dl
                        name.endsWith(".sha256", ignoreCase = true) && checksumUrl.isBlank() -> checksumUrl = dl
                    }
                }
                if (tag.isBlank() || apkUrl.isBlank()) return@use null

                val notes = json.optString("body", "")
                val expected = fetchChecksum(checksumUrl) ?: parseSha256(notes)
                    ?: throw SecurityException("This release publishes no SHA-256 checksum. Refusing to update.")

                ReleaseInfo(
                    versionName = tag,
                    apkUrl = apkUrl,
                    notes = notes,
                    isNewer = isNewerVersion(tag, BuildConfig.VERSION_NAME),
                    expectedSha256 = expected
                )
            }
        }.getOrNull() ?: checkLatestViaWebFallback()
    }

    /**
     * Rate-limit-free fallback when api.github.com returns 403/429 on shared carrier IPs.
     * Resolves /releases/latest -> /releases/tag/<tag> and parses /releases/expanded_assets/<tag>,
     * keeping DowniNativeUtils.isAllowedUpdateUrl + SHA-256 + cert pinning intact.
     */
    private suspend fun checkLatestViaWebFallback(): ReleaseInfo? = withContext(Dispatchers.IO) {
        val latestReq = Request.Builder()
            .url("https://github.com/$GITHUB_REPO/releases/latest")
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("User-Agent", "DOWNI/${BuildConfig.VERSION_NAME}")
            .build()
        val rawTag = client.newCall(latestReq).execute().use { resp ->
            if (!resp.isSuccessful) return@withContext null
            val finalPath = resp.request.url.encodedPath
            val marker = "/releases/tag/"
            val idx = finalPath.indexOf(marker)
            if (idx < 0) return@withContext null
            finalPath.substring(idx + marker.length).trim('/')
        }
        if (rawTag.isBlank()) return@withContext null
        val tag = rawTag.removePrefix("v").removePrefix("V").trim()

        val assetsReq = Request.Builder()
            .url("https://github.com/$GITHUB_REPO/releases/expanded_assets/$rawTag")
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("User-Agent", "DOWNI/${BuildConfig.VERSION_NAME}")
            .build()
        val html = client.newCall(assetsReq).execute().use { resp ->
            if (!resp.isSuccessful) return@withContext null
            resp.body?.string().orEmpty()
        }
        val hrefRegex = Regex("""href=["']([^"']*?/releases/download/[^"']+)["']""")
        var apkUrl = ""
        var checksumUrl = ""
        for (m in hrefRegex.findAll(html)) {
            val rawHref = m.groupValues[1]
            val fullUrl = if (rawHref.startsWith("http")) rawHref else "https://github.com$rawHref"
            if (!DowniNativeUtils.isAllowedUpdateUrl(fullUrl)) continue
            when {
                fullUrl.endsWith(".apk", ignoreCase = true) && apkUrl.isBlank() -> apkUrl = fullUrl
                fullUrl.endsWith(".sha256", ignoreCase = true) && checksumUrl.isBlank() -> checksumUrl = fullUrl
            }
        }
        if (apkUrl.isBlank()) return@withContext null
        val expected = fetchChecksum(checksumUrl)
            ?: throw SecurityException("This release publishes no SHA-256 checksum. Refusing to update.")

        ReleaseInfo(
            versionName = tag,
            apkUrl = apkUrl,
            notes = "",
            isNewer = isNewerVersion(tag, BuildConfig.VERSION_NAME),
            expectedSha256 = expected
        )
    }

    private suspend fun fetchChecksum(url: String): String? = withContext(Dispatchers.IO) {
        if (url.isBlank() || !DowniNativeUtils.isAllowedUpdateUrl(url)) return@withContext null
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "DOWNI/${BuildConfig.VERSION_NAME}")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@withContext null
            parseSha256(resp.body?.string())
        }
    }

    suspend fun downloadAndInstall(
        context: Context,
        apkUrl: String,
        expectedSha256: String?,
        onProgress: (Int) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        if (!DowniNativeUtils.isAllowedUpdateUrl(apkUrl)) {
            throw SecurityException("Update URL is not on the allowed host list.")
        }
        val expected = parseSha256(expectedSha256)
            ?: throw SecurityException("No checksum for this release. Not installing.")

        val outFile = File(context.cacheDir, "downi-update.apk")
        val digest = MessageDigest.getInstance("SHA-256")
        val req = Request.Builder().url(apkUrl).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Update download failed (HTTP ${resp.code}).")
            val body = resp.body ?: throw IllegalStateException("Update download returned no data.")
            val total = body.contentLength()
            var readTotal = 0L
            val buf = ByteArray(16 * 1024)
            body.byteStream().use { input ->
                FileOutputStream(outFile).use { output ->
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        readTotal += n
                        if (total > 0) {
                            onProgress(((readTotal * 100) / total).toInt().coerceIn(0, 100))
                        }
                    }
                }
            }
        }

        val actualHash = digest.digest().toHex()
        if (!actualHash.equals(expected, ignoreCase = true)) {
            outFile.delete()
            throw SecurityException("Update checksum mismatch. The file was altered; nothing was installed.")
        }

        val actualCert = apkCertificateSha256(context, outFile)
        if (!actualCert.equals(RELEASE_CERT_SHA256, ignoreCase = true)) {
            outFile.delete()
            throw SecurityException("Update was signed by a different key. Nothing was installed.")
        }

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
        true
    }

    @Suppress("DEPRECATION")
    private fun apkCertificateSha256(context: Context, apk: File): String {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val info = context.packageManager.getPackageArchiveInfo(apk.absolutePath, flags)
            ?: throw SecurityException("Could not read the downloaded APK.")
        val signature = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners?.firstOrNull()
        } else {
            info.signatures?.firstOrNull()
        } ?: throw SecurityException("The downloaded APK has no signature.")
        return MessageDigest.getInstance("SHA-256").digest(signature.toByteArray()).toHex()
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02X".format(it.toInt() and 0xFF) }

    internal fun isNewerVersion(remote: String, local: String): Boolean {
        val numRegex = Regex("""\d+""")
        val r = numRegex.findAll(remote).mapNotNull { it.value.toIntOrNull() }.take(4).toList()
        val l = numRegex.findAll(local).mapNotNull { it.value.toIntOrNull() }.take(4).toList()
        val max = maxOf(r.size, l.size)
        for (i in 0 until max) {
            val rv = r.getOrElse(i) { 0 }
            val lv = l.getOrElse(i) { 0 }
            if (rv != lv) return rv > lv
        }
        return false
    }
}
