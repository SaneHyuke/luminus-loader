package com.luminus.dsuloader.image

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import java.util.zip.ZipInputStream

class GsiImageInspector(private val resolver: ContentResolver) {
    fun inspect(uri: Uri): ImageInspection {
        val displayName = displayName(uri) ?: return ImageInspection.Invalid(
            ImageInspection.Reason.UNSUPPORTED_FORMAT,
        )
        val lowerName = displayName.lowercase()

        return when {
            lowerName.endsWith(".zip") -> inspectDsuArchive(uri, displayName)
            lowerName.endsWith(".img.gz") || lowerName.endsWith(".raw.gz") ->
                ImageInspection.Valid(
                    GsiImage(uri, displayName, GsiImage.Container.GZIP_IMAGE, listOf("system")),
                )
            lowerName.endsWith(".img") || lowerName.endsWith(".raw") ->
                ImageInspection.Valid(
                    GsiImage(uri, displayName, GsiImage.Container.RAW_IMAGE, listOf("system")),
                )
            else -> ImageInspection.Invalid(ImageInspection.Reason.UNSUPPORTED_FORMAT)
        }
    }

    private fun inspectDsuArchive(uri: Uri, displayName: String): ImageInspection {
        val partitions = mutableSetOf<String>()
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
                        if (partition != null) partitions += partition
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
            GsiImage(uri, displayName, GsiImage.Container.DSU_ARCHIVE, partitions.sorted()),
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
