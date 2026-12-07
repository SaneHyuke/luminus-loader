package com.luminus.dsuloader.image

import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

data class GsiMetadata(
    val androidVersion: String? = null,
    val securityPatch: String? = null,
    val manufacturer: String? = null,
    val model: String? = null,
    val cpuAbi: String? = null,
    val trebleEnabled: String? = null,
    val buildId: String? = null,
    val displayId: String? = null,
) {
    fun isEmpty(): Boolean = listOf(
        androidVersion, securityPatch, manufacturer, model, cpuAbi, trebleEnabled, buildId, displayId,
    ).all { it.isNullOrBlank() }
}

object GsiMetadataInspector {
    private val KEYS = listOf(
        "ro.build.version.release",
        "ro.build.version.security_patch",
        "ro.product.system.manufacturer",
        "ro.product.system.model",
        "ro.product.cpu.abi",
        "ro.treble.enabled",
        "ro.build.display.id",
        "ro.build.id",
    )
    private val KEY_MARKER = "ro.build.version.release=".toByteArray(Charsets.US_ASCII)

    fun inspect(file: File, maxScanBytes: Long = 256L * 1024L * 1024L): GsiMetadata {
        if (!file.exists() || !file.isFile) return GsiMetadata()
        return file.inputStream().buffered().use { inspect(it, maxScanBytes) }
    }

    fun inspectPreparedImage(file: File, maxScanBytes: Long = 256L * 1024L * 1024L): GsiMetadata {
        if (!file.exists() || !file.isFile) return GsiMetadata()
        val name = file.name.lowercase()
        return try {
            when {
                name.endsWith(".gz") -> {
                    FileInputStream(file).buffered().use { fis ->
                        GZIPInputStream(fis).use { gis -> inspect(gis, maxScanBytes) }
                    }
                }
                name.endsWith(".img") || name.endsWith(".raw") -> inspect(file, maxScanBytes)
                else -> GsiMetadata()
            }
        } catch (_: Throwable) {
            GsiMetadata()
        }
    }

    fun inspect(input: InputStream, maxScanBytes: Long = 256L * 1024L * 1024L): GsiMetadata {
        val blockSize = 256 * 1024
        val overlap = 8 * 1024
        val buffer = ByteArray(blockSize + overlap)
        var carry = 0
        var scanned = 0L
        var foundWindow: ByteArray? = null

        while (scanned < maxScanBytes) {
            val toRead = minOf(blockSize.toLong(), maxScanBytes - scanned).toInt()
            val read = readUpTo(input, buffer, carry, toRead)
            if (read <= 0) break
            val total = carry + read
            val window = buffer.copyOf(total)
            val idx = indexOf(window, KEY_MARKER, 0, total)
            if (idx >= 0) {
                // Capture a generous region around the hit (build.prop is contiguous text).
                // Read forward some more to get the rest of the props block.
                val extra = ByteArray(256 * 1024)
                val extraRead = readUpTo(input, extra, 0, extra.size)
                foundWindow = window.copyOfRange(maxOf(0, idx - 16 * 1024), total) + extra.copyOf(extraRead)
                break
            }
            scanned += read
            // keep overlap tail
            carry = minOf(overlap, total)
            System.arraycopy(buffer, total - carry, buffer, 0, carry)
        }

        val source = foundWindow ?: return GsiMetadata()
        return parseProps(extractReadableStrings(source))
    }

    fun parseProps(text: String): GsiMetadata {
        val map = mutableMapOf<String, String>()
        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trim().trimEnd('\u0000')
            if (line.isEmpty()) return@forEach
            val eq = line.indexOf('=')
            if (eq > 0) {
                val key = line.substring(0, eq).trim()
                val value = line.substring(eq + 1).trim()
                if (key in KEYS && value.isNotEmpty() && key !in map) {
                    map[key] = value
                    return@forEach
                }
            }
            // Fallback: key may be embedded in binary garbage that survived as printable chars.
            for (key in KEYS) {
                if (key in map) continue
                val marker = "$key="
                val pos = line.indexOf(marker)
                if (pos < 0) continue
                // Accept if at start or preceded by a non-alnum/._ char
                if (pos > 0) {
                    val prev = line[pos - 1]
                    if (prev.isLetterOrDigit() || prev == '_' || prev == '.') continue
                }
                val value = line.substring(pos + marker.length).trim()
                if (value.isNotEmpty()) map[key] = value
            }
        }
        return GsiMetadata(
            androidVersion = map["ro.build.version.release"],
            securityPatch = map["ro.build.version.security_patch"],
            manufacturer = map["ro.product.system.manufacturer"],
            model = map["ro.product.system.model"],
            cpuAbi = map["ro.product.cpu.abi"],
            trebleEnabled = map["ro.treble.enabled"],
            buildId = map["ro.build.id"],
            displayId = map["ro.build.display.id"],
        )
    }

    fun isAbiCompatible(gsiAbi: String?, deviceAbis: List<String>): Boolean? {
        val abi = gsiAbi?.trim()?.lowercase() ?: return null
        if (abi.isEmpty()) return null
        val supported = deviceAbis.map { it.lowercase() }
        if (supported.isEmpty()) return null
        return when {
            abi == "arm64-v8a" -> supported.any { it == "arm64-v8a" }
            abi == "armeabi-v7a" -> supported.any { it == "armeabi-v7a" || it == "arm64-v8a" }
            abi == "x86_64" -> supported.any { it == "x86_64" }
            abi == "x86" -> supported.any { it == "x86" || it == "x86_64" }
            else -> supported.any { it == abi }
        }
    }

    private fun extractReadableStrings(bytes: ByteArray): String {
        // Keep printable ASCII and newlines; replace others with newline to separate junk.
        val sb = StringBuilder(bytes.size)
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            if (c == 0x0A || c == 0x0D || (c in 0x20..0x7E)) {
                sb.append(c.toChar())
            } else {
                sb.append('\n')
            }
        }
        return sb.toString()
    }

    private fun indexOf(haystack: ByteArray, needle: ByteArray, start: Int, end: Int): Int {
        if (needle.isEmpty()) return -1
        val limit = end - needle.size
        outer@ for (i in start..limit) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun readUpTo(input: InputStream, buffer: ByteArray, offset: Int, length: Int): Int {
        var pos = offset
        var remaining = length
        var total = 0
        while (remaining > 0) {
            val n = input.read(buffer, pos, remaining)
            if (n < 0) break
            pos += n
            remaining -= n
            total += n
        }
        return total
    }
}
