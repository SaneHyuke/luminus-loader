package com.luminus.dsuloader.image

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import org.tukaani.xz.XZInputStream
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

class GsiImageInspector(private val resolver: ContentResolver) {
    fun inspect(uri: Uri): ImageInspection {
        val displayName = displayName(uri) ?: return ImageInspection.Invalid(
            ImageInspection.Reason.UNSUPPORTED_FORMAT,
        )
        return when (GsiImageFormat.containerForName(displayName)) {
            GsiImage.Container.DSU_ARCHIVE -> inspectDsuArchive(uri, displayName)
            GsiImage.Container.XZ_IMAGE -> inspectXz(uri, displayName)
            GsiImage.Container.GZIP_IMAGE -> inspectGzip(uri, displayName)
            GsiImage.Container.RAW_IMAGE -> inspectRaw(uri, displayName)
            GsiImage.Container.ZIP_IMAGE -> inspectDsuArchive(uri, displayName)
            null -> ImageInspection.Invalid(ImageInspection.Reason.UNSUPPORTED_FORMAT)
        }
    }

    private fun inspectRaw(uri: Uri, displayName: String): ImageInspection {
        val size = resolver.openInputStream(uri)?.use { input ->
            countBytes(input)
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
            GZIPInputStream(input.buffered()).use { gzip -> countBytes(gzip) }
        } catch (_: Exception) {
            return ImageInspection.Invalid(ImageInspection.Reason.INVALID_ARCHIVE)
        }
        if (size == 0L) return ImageInspection.Invalid(ImageInspection.Reason.EMPTY_FILE)
        return ImageInspection.Valid(
            GsiImage(uri, displayName, GsiImage.Container.GZIP_IMAGE, listOf("system"), size),
        )
    }

    private fun inspectXz(uri: Uri, displayName: String): ImageInspection {
        val size = try {
            val input = resolver.openInputStream(uri)
                ?: return ImageInspection.Invalid(ImageInspection.Reason.EMPTY_FILE)
            XZInputStream(input.buffered()).use { xz -> countBytes(xz) }
        } catch (_: Exception) {
            return ImageInspection.Invalid(ImageInspection.Reason.INVALID_ARCHIVE)
        }
        if (size == 0L) return ImageInspection.Invalid(ImageInspection.Reason.EMPTY_FILE)
        return ImageInspection.Valid(
            GsiImage(uri, displayName, GsiImage.Container.XZ_IMAGE, listOf("system"), size),
        )
    }

    private fun inspectDsuArchive(uri: Uri, displayName: String): ImageInspection {
        val partitions = mutableSetOf<String>()
        var systemImageSize: Long? = null
        var systemEntryName: String? = null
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
                        val simpleName = name.substringAfterLast('/')
                        val partition = PARTITION_FILE.matchEntire(simpleName)
                            ?.groupValues?.get(1)
                        if (partition != null) {
                            partitions += partition
                            if (partition == "system") {
                                systemEntryName = name
                                systemImageSize = entry.size.takeIf { it > 0 }
                            }
                        }
                    }
                    zip.closeEntry()
                }
            }
        } catch (_: Exception) {
            return ImageInspection.Invalid(ImageInspection.Reason.INVALID_ARCHIVE)
        }

        if (partitions.isEmpty() || "system" !in partitions) {
            return ImageInspection.Invalid(ImageInspection.Reason.MISSING_SYSTEM_PARTITION)
        }

        return ImageInspection.Valid(
            GsiImage(
                source = uri,
                displayName = displayName,
                container = GsiImage.Container.DSU_ARCHIVE,
                partitions = partitions.sorted(),
                systemImageSizeBytes = systemImageSize,
                zipSystemEntryName = systemEntryName,
            ),
        )
    }

    private fun countBytes(input: java.io.InputStream): Long {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
        }
        return total
    }

    private fun displayName(uri: Uri): String? {
        val fromProvider = try {
            resolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                cursor.getString(0)
            }
        } catch (_: Throwable) {
            null
        }
        return fromProvider ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    private companion object {
        val PARTITION_FILE = GsiImageFormat.PARTITION_FILE
    }
}
