package com.luminus.dsuloader.image

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import java.util.zip.ZipInputStream
import java.util.zip.GZIPInputStream

class GsiImageInspector(private val resolver: ContentResolver) {
    fun inspect(uri: Uri): ImageInspection {
        val displayName = displayName(uri) ?: return ImageInspection.Invalid(
            ImageInspection.Reason.UNSUPPORTED_FORMAT,
        )
        val lowerName = displayName.lowercase()

        return when {
            lowerName.endsWith(".zip") -> inspectDsuArchive(uri, displayName)
            lowerName.endsWith(".img.gz") || lowerName.endsWith(".raw.gz") -> inspectGzip(uri, displayName)
            lowerName.endsWith(".img") || lowerName.endsWith(".raw") -> inspectRaw(uri, displayName)
            else -> ImageInspection.Invalid(ImageInspection.Reason.UNSUPPORTED_FORMAT)
        }
    }

    private fun inspectRaw(uri: Uri, displayName: String): ImageInspection {
        val size = resolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0L
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
            }
            total
        } ?: 0L
        if (size == 0L) return ImageInspection.Invalid(ImageInspection.Reason.EMPTY_FILE)
        return ImageInspection.Valid(
            GsiImage(uri, displayName, GsiImage.Container.RAW_IMAGE, listOf("system"), size),
        )
    }

    private fun inspectGzip(uri: Uri, displayName: String): ImageInspection {
        val size = try {
            val input = resolver.openInputStream(uri)
                ?: return ImageInspection.Invalid(ImageInspection.Reason.EMPTY_FILE)
            GZIPInputStream(input.buffered()).use { gzip ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0L
                while (true) {
                    val count = gzip.read(buffer)
                    if (count < 0) break
                    total += count
                }
                total
            }
        } catch (_: Exception) {
            return ImageInspection.Invalid(ImageInspection.Reason.INVALID_ARCHIVE)
        }
        if (size == 0L) return ImageInspection.Invalid(ImageInspection.Reason.EMPTY_FILE)
        return ImageInspection.Valid(
            GsiImage(uri, displayName, GsiImage.Container.GZIP_IMAGE, listOf("system"), size),
        )
    }

    private fun inspectDsuArchive(uri: Uri, displayName: String): ImageInspection {
        val partitions = mutableSetOf<String>()
        var systemImageSize: Long? = null
        try {
            val stream = resolver.openInputStream(uri)
                ?: return ImageInspection.Invalid(ImageInspection.Reason.EMPTY_FILE)
            ZipInputStream(stream.buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name
                    if (name.startsWith('/') || name.split('/').any { it == ".." }) {
                        return ImageInspection.Invalid(ImageInspection.Reason.UNSAFE_ARCHIVE_ENTRY)
                    }

                    if (!entry.isDirectory) {
                        val partition = PARTITION_FILE.matchEntire(name.substringAfterLast('/'))
                            ?.groupValues?.get(1)
                        if (partition != null) {
                            partitions += partition
                            if (partition == "system") systemImageSize = entry.size.takeIf { it > 0 }
                        }
                    }
                    zip.closeEntry()
                }
            }
        } catch (_: Exception) {
            return ImageInspection.Invalid(ImageInspection.Reason.INVALID_ARCHIVE)
        }

        if (partitions.isEmpty()) {
            return ImageInspection.Invalid(ImageInspection.Reason.MISSING_SYSTEM_PARTITION)
        }
        if ("system" !in partitions) {
            return ImageInspection.Invalid(ImageInspection.Reason.MISSING_SYSTEM_PARTITION)
        }

        return ImageInspection.Valid(
            GsiImage(uri, displayName, GsiImage.Container.DSU_ARCHIVE, partitions.sorted(), systemImageSize),
        )
    }

    private fun displayName(uri: Uri): String? = resolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null,
    )?.use { cursor ->
        if (!cursor.moveToFirst()) return@use null
        cursor.getString(0)
    }

    private companion object {
        val PARTITION_FILE = Regex("(system|product|vendor|system_ext|odm)\\.(img|raw)")
    }
}
