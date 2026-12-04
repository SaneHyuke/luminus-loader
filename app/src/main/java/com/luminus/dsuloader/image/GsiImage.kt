package com.luminus.dsuloader.image

import android.net.Uri

data class GsiImage(
    val source: Uri,
    val displayName: String,
    val container: Container,
    val partitions: List<String>,
    val systemImageSizeBytes: Long? = null,
) {
    enum class Container { RAW_IMAGE, GZIP_IMAGE, DSU_ARCHIVE }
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
