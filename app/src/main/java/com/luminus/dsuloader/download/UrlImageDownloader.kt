package com.luminus.dsuloader.download

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class DownloadProgress(
    val bytesRead: Long,
    val totalBytes: Long?,
    val percent: Int?,
    val bytesPerSecond: Long? = null,
)

object UrlImageDownloader {

    fun isSupportedImageUrl(url: String): Boolean {
        val u = url.trim().lowercase()
        if (!(u.startsWith("http://") || u.startsWith("https://"))) return false
        val path = u.substringBefore('?').substringBefore('#')
        return listOf(".img", ".raw", ".img.gz", ".raw.gz", ".img.xz", ".raw.xz", ".zip").any { path.endsWith(it) }
    }

    fun guessFileName(url: String): String {
        val raw = url.substringBefore('?').substringBefore('#').substringAfterLast('/').ifBlank { "gsi-image" }
        return raw
    }

    suspend fun download(
        url: String,
        destination: File,
        shouldCancel: () -> Boolean = { false },
        onProgress: (DownloadProgress) -> Unit = {},
    ): File = withContext(Dispatchers.IO) {
        destination.parentFile?.let { if (!it.exists()) it.mkdirs() }
        var currentUrl = url.trim()
        var redirects = 0
        var connection: HttpURLConnection? = null
        try {
            while (true) {
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", "LUMINUS-DSU-Loader/2.6")
                    setRequestProperty("Accept", "*/*")
                }
                connection = conn
                val code = conn.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    val location = conn.getHeaderField("Location") ?: error("Redirect without Location")
                    conn.disconnect()
                    currentUrl = URL(URL(currentUrl), location).toString()
                    redirects++
                    if (redirects > 8) error("Too many redirects")
                    continue
                }
                if (code !in 200..299) error("HTTP $code")

                val total = conn.getHeaderFieldLong("Content-Length", -1L).takeIf { it > 0 }
                var readTotal = 0L
                var lastBytes = 0L
                var lastTime = System.nanoTime()
                conn.inputStream.use { input ->
                    FileOutputStream(destination).buffered().use { out ->
                        val buf = ByteArray(128 * 1024)
                        while (true) {
                            if (shouldCancel()) throw CancellationException("Cancelled")
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            readTotal += n
                            val now = System.nanoTime()
                            val elapsed = now - lastTime
                            if (elapsed >= 500_000_000L) {
                                val speed = ((readTotal - lastBytes) * 1_000_000_000L) / elapsed
                                lastBytes = readTotal
                                lastTime = now
                                val pct = if (total != null) ((readTotal * 100) / total).toInt().coerceIn(0, 100) else null
                                onProgress(DownloadProgress(readTotal, total, pct, speed))
                            }
                        }
                    }
                }
                val pct = if (total != null) 100 else null
                onProgress(DownloadProgress(readTotal, total, pct, null))
                return@withContext destination
            }
        } catch (t: Throwable) {
            runCatching { if (destination.exists()) destination.delete() }
            throw t
        } finally {
            try { connection?.disconnect() } catch (_: Throwable) {}
        }
        @Suppress("UNREACHABLE_CODE")
        destination
    }
}
