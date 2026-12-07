package com.luminus.dsuloader.image

import android.net.Uri

data class GsiImage(
    val source: Uri,
    val displayName: String,
    val container: Container,
    val partitions: List<String>,
    val systemImageSizeBytes: Long? = null,
    /** Name of the entry inside a ZIP that contains the system image, when applicable. */
    val zipSystemEntryName: String? = null,
) {
    enum class Container {
        RAW_IMAGE,
        GZIP_IMAGE,
        XZ_IMAGE,
        ZIP_IMAGE,
        DSU_ARCHIVE,
    }

    val isDsuPackage: Boolean get() = container == Container.DSU_ARCHIVE
    val needsExtraction: Boolean get() = container != Container.DSU_ARCHIVE
}

sealed interface ImageInspection {
    data class Valid(val image: GsiImage) : ImageInspection
    data class Invalid(val reason: Reason) : ImageInspection

    enum class Reason {
        UNSUPPORTED_FORMAT,
        EMPTY_FILE,
        INVALID_ARCHIVE,
        MISSING_SYSTEM_PARTITION,
        UNSAFE_ARCHIVE_ENTRY,
    }
}
